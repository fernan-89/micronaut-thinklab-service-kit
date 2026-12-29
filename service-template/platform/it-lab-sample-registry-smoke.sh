#!/usr/bin/env bash
# Live proof of it-lab-sample-registry through the platform gateway: its lifecycle, twenty requests with one name, the other organisation, and every
# change on the ledger. With the token security on, give it THINKLAB_TOKEN (a staff token) and TENANT_ID (the organisation of that token).
set -uo pipefail
api="${GATEWAY_URL:-http://localhost:8088}/it-lab-sample-registry/v1"
ledger="${LEDGER_URL:-http://localhost:8094}/compliance-audit-ledger/v1"
checks=0
failed=0
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

uuid() { python3 -c 'import uuid; print(uuid.uuid4())'; }
read_json() { python3 -c "import json,sys; d=json.load(sys.stdin); print($1)"; }

tenant="${TENANT_ID:-$(uuid)}"
run=$(uuid)
auth=()
[[ -n "${THINKLAB_TOKEN:-}" ]] && auth=(-H "Authorization: Bearer $THINKLAB_TOKEN")

# call METHOD URL [BODY] [TENANT] -> "<body>\n<status>"
call() {
  local args=(-sS -X "$1" -w '\n%{http_code}' -H "X-Tenant-Id: ${4:-$tenant}" -H "X-Executor: smoke" "${auth[@]}")
  [[ -n "${3:-}" ]] && args+=(-H 'Content-Type: application/json' -d "$3")
  curl "${args[@]}" "$2"
}
status() { call "$@" | tail -1; }
body() { call "$@" | sed '$d'; }

check() {
  checks=$((checks + 1))
  if [[ "$2" == "$3" ]]; then echo "PASS  $1"; else failed=$((failed + 1)); echo "FAIL  $1 -> expected [$2], got [$3]"; fi
}

created=$(call POST "$api/initiate" "{\"name\":\"First $run\"}")
id=$(sed '$d' <<<"$created" | read_json "d['id']")
check 'one is created (201), ACTIVE' '201/ACTIVE' "$(tail -1 <<<"$created")/$(sed '$d' <<<"$created" | read_json "d['status']")"
check 'the same name in the same organisation is a conflict (409)' 409 "$(status POST "$api/initiate" "{\"name\":\"First $run\"}")"
check 'without a name it is refused (400)' 400 "$(status POST "$api/initiate" '{"name":" "}')"
check 'an update is accepted (204) and kept' "204/Renamed $run" \
  "$(status PUT "$api/$id/update" "{\"name\":\"Renamed $run\"}")/$(body GET "$api/$id/retrieve" | read_json "d['name']")"
check 'it is deactivated once (204), and not twice (409)' '204/409' "$(status PUT "$api/$id/control/deactivate")/$(status PUT "$api/$id/control/deactivate")"
check 'the list by status finds it' True "$(body GET "$api/retrieve?status=INACTIVE" | read_json "'$id' in [one['id'] for one in d]")"
check 'it is activated again (204), and the audit log keeps every step' '204/INITIATED,UPDATED,DEACTIVATED,ACTIVATED' \
  "$(status PUT "$api/$id/control/activate")/$(body GET "$api/$id/audit-log/retrieve" | read_json "','.join(entry['action'] for entry in d)")"

for i in $(seq 1 20); do echo "$(status POST "$api/initiate" "{\"name\":\"Race $run\"}")" >"$tmp/$i" & done
wait
check 'of twenty with one name at once, exactly one is created' '1 of 201, 19 of 409' "$(cat "$tmp"/* | grep -c 201) of 201, $(cat "$tmp"/* | grep -c 409) of 409"

if [[ -z "${THINKLAB_TOKEN:-}" ]]; then
  check 'another organisation does not see it (404)' 404 "$(status GET "$api/$id/retrieve" '' "$(uuid)")"
  recorded=0
  for _ in $(seq 1 40); do
    recorded=$(body GET "$ledger/retrieve?limit=500" | read_json "len([e for e in d if e['resourceType'] == 'it-lab-sample-registry'])")
    [[ "$recorded" -ge 4 ]] && break
    sleep 0.5
  done
  check 'the gateway recorded the changes on the ledger' True "$([[ "$recorded" -ge 4 ]] && echo True || echo "False ($recorded)")"
else
  check 'the token does not reach another organisation (403)' 403 "$(status GET "$api/$id/retrieve" '' "$(uuid)")"
  auth=()
  check 'without a token nothing is answered (401)' 401 "$(status GET "$api/$id/retrieve")"
fi

echo "IT Lab Sample Registry smoke: $checks checks, $failed failed"
[[ $failed -eq 0 ]]
