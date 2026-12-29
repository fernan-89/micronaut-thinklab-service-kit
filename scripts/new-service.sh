#!/usr/bin/env bash
# Creates a service of the platform from service-template (ADR-017), at the version of this kit, next to this repository, and connects it to the
# platform. It only writes files: creating the repository on GitHub, committing and pushing stay with a person. It never touches a service that exists.
#
#   scripts/new-service.sh <service> <Entity> <port> [--plural <words>] [--code <ABC>] [--workspace <directory>] [--no-platform]
#   scripts/new-service.sh it-contract-registry Contract 8116
#
#   service    the Service Domain, in kebab case; the repository becomes micronaut-<service>-service
#   Entity     its Control Record, in the case of a Java class: Contract, AssetTag
#   port       the port on the machine that runs the stack; no other service may use it
#   --plural   the plural of the entity in words, when adding an s is wrong: --plural "entries"
#   --code     the three letters of its error codes, ERR-ABC-00404; taken from the entity unless given
#   --no-platform   only the service: leave thinklab-platform, the gateway and the authentication service as they are
set -euo pipefail

kit_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
workspace="$(cd "$kit_dir/.." && pwd)"
template="$kit_dir/service-template"
plural="" code="" platform=true
names=()

fail() { echo "new-service: $*" >&2; exit 1; }
usage() { sed -n '2,/^set /p' "${BASH_SOURCE[0]}" | sed '$d; s/^# \{0,1\}//'; exit "${1:-0}"; }

while (($# > 0)); do
  case "$1" in
    -h | --help) usage ;;
    --no-platform) platform=false ;;
    --plural | --code | --workspace)
      (($# > 1)) || fail "$1 needs a value"
      case "$1" in --plural) plural=$2 ;; --code) code=$2 ;; --workspace) [[ -d "$2" ]] || fail "the workspace is missing: $2"; workspace=$(cd "$2" && pwd) ;; esac
      shift ;;
    -*) fail "unknown option $1" ;;
    *) names+=("$1") ;;
  esac
  shift
done
((${#names[@]} == 3)) || usage 1
service=${names[0]} entity=${names[1]} port=${names[2]}

# ---------------------------------------------------------------- the names

lower() { tr '[:upper:]' '[:lower:]' <<<"$1"; }
upper() { tr '[:lower:]' '[:upper:]' <<<"$1"; }
# "asset tags" -> "Asset Tags"
title() { local word out=""; for word in $1; do out+=" $(upper "${word:0:1}")${word:1}"; done; echo "${out:1}"; }
plural_of() {
  case "$1" in
    *[aeiou]y) echo "$1s" ;;
    *y) echo "${1%y}ies" ;;
    *s | *x | *z | *ch | *sh) echo "$1es" ;;
    *) echo "$1s" ;;
  esac
}
# Three letters: the first one and the next consonants, none twice. Vendor -> VND.
code_of() {
  local all rest out letter
  all=$(upper "${1//[^A-Za-z]/}")
  out=${all:0:1}
  rest="$(tr -d 'AEIOU' <<<"${all:1}")$(tr -cd 'AEIOU' <<<"${all:1}")XYZ"
  while ((${#out} < 3)); do
    letter=${rest:0:1} rest=${rest:1}
    [[ "$out" == *"$letter"* ]] || out+=$letter
  done
  echo "$out"
}

[[ "$service" =~ ^[a-z][a-z0-9]*(-[a-z0-9]+)+$ ]] || fail "the service is in kebab case with two words or more, as it-contract-registry: '$service'"
[[ "$entity" =~ ^[A-Z][A-Za-z0-9]+$ ]] || fail "the entity is written as a Java class, as AssetTag: '$entity'"
[[ "$port" =~ ^[0-9]+$ ]] && ((port >= 1024 && port <= 65535)) || fail "the port is a number from 1024 to 65535: '$port'"

singular=$(lower "$(sed -E 's/([A-Z]+)([A-Z][a-z])/\1 \2/g; s/([a-z0-9])([A-Z])/\1 \2/g' <<<"$entity")")
plural=$(lower "${plural:-$(plural_of "$singular")}")
[[ "$plural" =~ ^[a-z0-9]+( [a-z0-9]+)*$ && "$plural" != "$singular" ]] || fail "the plural is in words, and is not the singular: '$plural'"
code=${code:-$(code_of "$entity")}
[[ "$code" =~ ^[A-Z]{3}$ ]] || fail "the code is three capital letters: '$code'"
variable="$(lower "${entity:0:1}")${entity:1}"
service_title=$(title "${service//-/ }")
case "$service_title" in "It "* | "Ci "*) service_title="$(upper "${service_title:0:2}")${service_title:2}" ;; esac

# A variable of the generated code has the name of the entity, and these names are taken.
case " abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for goto if \
implements import instanceof int interface long native new package private protected public return short static strictfp super switch synchronized \
this throw throws transient try void volatile while true false null var record yield " in *" $variable "*) fail "'$variable' is a word of Java; give the entity another name" ;; esac
case " Object String List Map UUID Instant Function Mono Flux Status AuditEntry Filters Updates Sorts Indexes " in
  *" $entity "*) fail "$entity is a class the generated code already uses; give the entity another name" ;;
esac

# ---------------------------------------------------------------- what must not exist yet

repository="micronaut-$service-service"
target="$workspace/$repository"
platform_dir="$workspace/thinklab-platform"
gateway="$workspace/micronaut-platform-gateway-service/src/main/resources/application.yml"
authentication="$workspace/micronaut-party-authentication-service/src/main/resources/application.yml"

[[ ! -e "$target" ]] || fail "$target already exists; a service that exists is never touched"
taken=$(grep -rlF "\"ERR-$code-" "$workspace"/micronaut-*-service/src/main/java 2>/dev/null | head -1 || true)
taken=${taken#"$workspace"/}
[[ -z "$taken" ]] || fail "the errors ERR-$code-* are of ${taken%%/*}; choose another with --code"
if $platform; then
  for needed in "$platform_dir/scripts/stack/services.sh" "$gateway" "$authentication"; do
    [[ -f "$needed" ]] || fail "$needed is missing: clone it next to the kit, or use --no-platform"
  done
  ! grep -qE "\|$service\|" "$platform_dir/scripts/stack/services.sh" || fail "$service is already in the platform"
  ! grep -qE "127\.0\.0\.1:$port:|\"$port:" "$platform_dir/docker-compose.yml" || fail "the port $port is already used in docker-compose.yml"
fi

staged=$(mktemp -d)
trap 'rm -rf "$staged"' EXIT

# ---------------------------------------------------------------- the service

version=$(sed -nE "s/^version *= *'([^']+)'.*/\1/p" "$kit_dir/build.gradle")
[[ -n "$version" ]] || fail "no version in $kit_dir/build.gradle"

# From the longest name to the shortest, so that none is replaced inside another.
rename() {
  sed -e "s/0\.0\.0-kit/$version/g" -e "s/8999/$port/g" \
    -e "s/IT Lab Sample Registry/$service_title/g" -e "s/it-lab-sample-registry/$service/g" \
    -e "s/it_lab_sample_registry/${service//-/_}/g" -e "s/IT_LAB_SAMPLE_REGISTRY/$(upper "${service//-/_}")/g" \
    -e "s/lab_samples/${plural// /_}/g" -e "s/lab samples/$plural/g" \
    -e "s/LabSample/$entity/g" -e "s/labSample/$variable/g" -e "s/lab-sample/${singular// /-}/g" \
    -e "s/lab sample/$singular/g" -e "s/Lab sample/$(upper "${singular:0:1}")${singular:1}/g" -e "s/Lab Sample/$(title "$singular")/g" \
    -e "s/LSM/$code/g" -e "s/lsm/$(lower "$code")/g"
}

generated="$staged/service"
(cd "$template" && find . -type f ! -path './platform/*' ! -path './build/*' ! -path './.gradle/*') | while IFS= read -r file; do
  to="$generated/$(rename <<<"${file#./}")"
  mkdir -p "$(dirname "$to")"
  rename <"$template/$file" >"$to"
done
# The same in every repository, so there is one copy: the one of the kit.
for same in .editorconfig .gitattributes .gitignore LICENSE gradlew gradlew.bat gradle/wrapper; do
  mkdir -p "$(dirname "$generated/$same")"
  cp -Rp "$kit_dir/$same" "$generated/$same"
done
chmod +x "$generated/gradlew"

# ---------------------------------------------------------------- the platform

# Each file is changed in a copy, and the copies go to their places only when all of them worked.
edited=()
edit() { mkdir -p "$staged/edited/$(dirname "${1#"$workspace"/}")"; cp "$1" "$staged/edited/${1#"$workspace"/}"; edited+=("${1#"$workspace"/}"); }
# insert FILE LINE_NUMBER TEXT: the text becomes the lines after that one.
insert() {
  local copy="$staged/edited/${1#"$workspace"/}"
  [[ -n "$2" ]] || fail "did not find where to add $service in $1"
  { head -n "$2" "$copy"; printf '%s\n' "$3"; tail -n "+$(($2 + 1))" "$copy"; } >"$staged/next"
  cat "$staged/next" >"$copy"
}
# The number of the last line that matches, of the file as it is being edited.
last() { grep -nE "$2" "$staged/edited/${1#"$workspace"/}" | tail -1 | cut -d: -f1 || true; }
before() { [[ -z "$1" ]] || echo $(($1 - 1)); }
# The line above the first one that matches and above the comment that belongs to it.
above() {
  awk -v wanted="$2" '$0 ~ wanted { print (start ? start : NR) - 1; exit } /^ *#/ { if (!start) start = NR; next } { start = 0 }' "$staged/edited/${1#"$workspace"/}"
}
# The last line of the first run of lines that match, after the one that opens the block.
last_in() {
  awk -v opens="$2" -v wanted="$3" '$0 ~ opens { inside = 1; next } inside && $0 ~ wanted { found = NR; next } found { exit } END { if (found) print found }' \
    "$staged/edited/${1#"$workspace"/}"
}

if $platform; then
  file="$platform_dir/scripts/stack/services.sh"; edit "$file"
  insert "$file" "$(last "$file" '^  "micronaut-[^|]+\|[^|]+\|[0-9]+"$')" "  \"$repository|$service|$port\""

  # The last line of the two lists has no comma, so the new one goes before it.
  file="$platform_dir/scripts/stack/build.ps1"; edit "$file"
  insert "$file" "$(before "$(last "$file" "^    'micronaut-[a-z0-9-]+-service'")")" "    '$repository',"
  file="$platform_dir/scripts/e2e/Common.ps1"; edit "$file"
  insert "$file" "$(before "$(last "$file" "^    \[pscustomobject\]@\{ Name = 'micronaut-")")" \
    "$(printf "    [pscustomobject]@{ Name = %-53s Port = %s; Db = 'thinklab_%s_db' }," "'$repository';" "$port" "${service//-/_}")"

  file="$platform_dir/README.md"; edit "$file"
  insert "$file" "$(last "$file" '^\| [a-z0-9-]+ \| [0-9]+ \| `micronaut-')" "| $service | $port | \`$repository\` |"

  file="$platform_dir/docker-compose.yml"; edit "$file"
  insert "$file" "$(above "$file" '^  gateway:')" "  # $service_title: one line about what it is for.
  $service:
    <<: *service
    build: ../$repository
    image: thinklab/$service:local
    ports: [\"127.0.0.1:$port:8080\"]
    environment:
      <<: *service-env
      MONGODB_URI: mongodb://mongo:27017/thinklab_${service//-/_}_db?replicaSet=thinklab-rs0
"
  insert "$file" "$(last_in "$file" '^  gateway:' '^      GATEWAY_[A-Z0-9_]+_URL: http:')" "      GATEWAY_$(upper "${service//-/_}")_URL: http://$service:8080"

  smoke="$platform_dir/scripts/e2e/$service-smoke.sh"
  mkdir -p "$staged/edited/$(dirname "${smoke#"$workspace"/}")"
  rename <"$template/platform/it-lab-sample-registry-smoke.sh" >"$staged/edited/${smoke#"$workspace"/}"
  file="$platform_dir/.github/workflows/e2e.yml"; edit "$file"
  insert "$file" "$(above "$file" '^      - name: Turn the token security on')" "      - name: $service_title smoke (its lifecycle, twenty requests with one name, the other organisation, recorded on the ledger)
        timeout-minutes: 15
        run: thinklab-platform/scripts/e2e/$service-smoke.sh
"

  file="$gateway"; edit "$file"
  insert "$file" "$(last_in "$file" '^  routes:' '^    [a-z0-9-]+: [$][{]GATEWAY_')" \
    "    $service: \${GATEWAY_$(upper "${service//-/_}")_URL:\`http://localhost:$port\`}"
  file="$authentication"; edit "$file"
  insert "$file" "$(last "$file" '^      thinklab-[a-z0-9-]+-service: \$\{THINKLAB_CLIENT_SECRET:\}')" \
    "      thinklab-$service-service: \${THINKLAB_CLIENT_SECRET:}"
fi

# ---------------------------------------------------------------- everything worked: write

mv "$generated" "$target"
for file in ${edited[@]+"${edited[@]}"}; do cat "$staged/edited/$file" >"$workspace/$file"; done
if $platform; then cat "$staged/edited/${smoke#"$workspace"/}" >"$smoke"; chmod +x "$smoke"; fi

echo "Created $target ($service_title, $entity, port $port, errors ERR-$code-*, kit $version)."
if $platform; then
  echo "Connected to the platform:"
  printf '  %s\n' "${edited[@]}" "${smoke#"$workspace"/}"
fi
cat <<NEXT
Next:
  1. cd $target && ./gradlew check
  2. Put your domain in place of the name and the description, and say in README.md and in docker-compose.yml what it is for.
  3. Create the repository $repository on GitHub, commit and push. The e2e of the platform clones it, so push it first.
NEXT
if $platform; then
  cat <<NEXT
  4. Choose the editions it belongs to, in thinklab-platform/scripts/stack/edition.sh and edition.ps1: enterprise at least. Until then no edition starts it.
NEXT
fi
