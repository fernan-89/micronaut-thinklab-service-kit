#!/usr/bin/env bash
# Raises the version of the kit in services that exist: the build and the CI of each name the same version (ADR-015), one line in each file.
#
#   scripts/raise-kit.sh [--to <version>] [--workspace <directory>] [--pull-requests] [<repository>...]
#   scripts/raise-kit.sh                                       every service next to the kit, to the version of this kit; only the files
#   scripts/raise-kit.sh --pull-requests micronaut-it-ipam-service      one service, on a branch of its master, as a draft pull request
#
#   --to              the version; the one of build.gradle unless given. It must be released
#   --pull-requests   for each service: a branch from origin/master, a commit, a push and a draft pull request (needs gh, signed in)
#
# A service with changes that were not committed is left as it is, and so is one already at that version. Nothing is merged.
set -euo pipefail

kit_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
workspace="$(cd "$kit_dir/.." && pwd)"
version="" pull_requests=false
services=()

fail() { echo "raise-kit: $*" >&2; exit 1; }
usage() { sed -n '2,/^set /p' "${BASH_SOURCE[0]}" | sed '$d; s/^# \{0,1\}//'; exit 0; }

while (($# > 0)); do
  case "$1" in
    -h | --help) usage ;;
    --pull-requests) pull_requests=true ;;
    --to | --workspace)
      (($# > 1)) || fail "$1 needs a value"
      if [[ "$1" == --to ]]; then version=$2; else [[ -d "$2" ]] || fail "the workspace is missing: $2"; workspace=$(cd "$2" && pwd); fi
      shift ;;
    -*) fail "unknown option $1" ;;
    *) services+=("$1") ;;
  esac
  shift
done

version=${version:-$(sed -nE "s/^version *= *'([^']+)'.*/\1/p" "$kit_dir/build.gradle")}
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || fail "the version has three numbers, as 0.9.0: '$version'"
# The CI of a service is read at the tag, so a version that is not released breaks the build of every service raised to it.
git -C "$kit_dir" ls-remote --exit-code --tags origin "refs/tags/v$version" >/dev/null || fail "v$version is not released"

if ((${#services[@]} == 0)); then
  for path in "$workspace"/micronaut-*-service; do [[ -f "$path/build.gradle" ]] && services+=("$(basename "$path")"); done
fi
((${#services[@]} > 0)) || fail "no service in $workspace"

# The one place in each file that names the kit.
plugin="(id 'com\.thinklab\.(mongodb-)?service' version ')[0-9.]+(')"
workflow="(micronaut-thinklab-service-kit/\.github/workflows/service-ci\.yml@v)[0-9.]+"
raise() {
  local file
  for file in build.gradle .github/workflows/ci.yml; do
    sed -E "s#$plugin#\1$version\3#; s#$workflow#\1$version#" "$file" >"$changed"
    cmp -s "$changed" "$file" || cat "$changed" >"$file"
  done
}

changed=$(mktemp)
trap 'rm -f "$changed"' EXIT
raised=0 skipped=0
skip() { echo "SKIP  $service: $1"; skipped=$((skipped + 1)); }

for service in "${services[@]}"; do
  cd "$workspace/$service" 2>/dev/null || { skip "not in $workspace"; continue; }
  if [[ ! -f .github/workflows/ci.yml ]] || ! grep -qE "$plugin" build.gradle || ! grep -qE "$workflow" .github/workflows/ci.yml; then
    skip "does not use the build of the kit"; continue
  fi
  [[ -z "$(git status --porcelain)" ]] || { skip "has changes that were not committed"; continue; }
  if $pull_requests; then
    git fetch -q origin master
    ! git ls-remote --exit-code --heads origin "refs/heads/kit-$version" >/dev/null || { skip "the branch kit-$version already exists"; continue; }
    before=$(git symbolic-ref -q --short HEAD || git rev-parse HEAD)
    git checkout -q -B "kit-$version" origin/master
  fi
  from=$(sed -nE "s#.*id 'com\.thinklab\.(mongodb-)?service' version '([0-9.]+)'.*#\2#p" build.gradle)
  raise
  if [[ -z "$(git status --porcelain)" ]]; then
    skip "already at $version"
  elif $pull_requests; then
    git commit -qam "build: the kit $version"
    git push -q -u origin "kit-$version"
    url=$(gh api "repos/{owner}/{repo}/pulls" -f title="build: the kit $version" -f head="kit-$version" -f base=master -F draft=true --jq .html_url -f body="Before: this service is built with the kit $from.

After: it is built with the kit $version. No code of the service changes.

**How:** the version goes up in \`build.gradle\` and in the CI, which the kit gives at the same version (kit ADR-015).")
    echo "OK    $service: $from -> $version, $url"
    raised=$((raised + 1))
  else
    echo "OK    $service: $from -> $version"
    raised=$((raised + 1))
  fi
  if $pull_requests; then git checkout -q "$before"; fi
done
echo "$raised raised, $skipped left as they were."
