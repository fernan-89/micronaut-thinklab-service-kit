#!/usr/bin/env bash
# What new-service.sh does with the names and what it refuses, without building anything: the CI builds a generated service in another job.
set -uo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
workspace=$(mktemp -d)
trap 'rm -rf "$workspace"' EXIT
failed=0

check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; else failed=1; echo "FAIL  $1 -> expected [$2], got [$3]"; fi; }
generate() { "$here/new-service.sh" --no-platform --workspace "$workspace" "$@" 2>&1; }
refuses() { local why=$1 out; shift; out=$(generate "$@") && out="accepted"; check "refused: $*" yes "$(grep -q "$why" <<<"$out" && echo yes || echo "$out")"; }
collection() { grep -rhoE 'COLLECTION = "[a-z_]+"' "$workspace/$1/src/main" | cut -d'"' -f2; }

generate it-asset-tag-registry AssetTag 8901 >/dev/null
generate ci-entry-registry Entry 8902 >/dev/null
generate vpn-profile-registry VPNProfile 8903 --plural "vpn profile records" --code VPR >/dev/null

one="$workspace/micronaut-it-asset-tag-registry-service"
check 'nothing of the template is left' '' "$(grep -rliE 'lab.?sample|lsm|0\.0\.0-kit|8999' "$workspace" | head -3)"
check 'nor in the names of the files' '' "$(find "$workspace" | grep -iE 'lab.?sample' | head -3)"
check 'a name of two words' 'asset_tags/yes' "$(collection micronaut-it-asset-tag-registry-service)/$(grep -q 'AssetTag assetTag' -r "$one/src/main" && echo yes)"
check 'a plural in -ies' entries "$(collection micronaut-ci-entry-registry-service)"
check 'a plural and a code that were given' 'vpn_profile_records/yes' \
  "$(collection micronaut-vpn-profile-registry-service)/$(grep -q '"ERR-VPR-00404"' -r "$workspace/micronaut-vpn-profile-registry-service/src/main" && echo yes)"
check 'the version is the one of the kit' "$(sed -nE "s/^version *= *'([^']+)'.*/\1/p" "$here/../build.gradle")" \
  "$(sed -nE "s/.*version '([^']+)'/\1/p" "$one/build.gradle")"
check 'the wrapper can be run' yes "$([[ -x "$one/gradlew" ]] && echo yes)"

refuses 'already exists' it-asset-tag-registry AssetTag 8904
refuses 'are of micronaut-it-asset-tag-registry-service' it-asset-registry Asset 8904
refuses 'is a word of Java' it-class-registry Class 8904
refuses 'already uses' it-status-registry Status 8904
refuses 'kebab case' ItContract Contract 8904
refuses 'as a Java class' it-contract-registry contract 8904
refuses 'from 1024 to 65535' it-contract-registry Contract 80
refuses 'workspace is missing' it-contract-registry Contract 8904 --workspace /nowhere
exit $failed
