#!/usr/bin/env bash
# What raise-kit.sh changes and what it leaves, on services made here, with a remote on the disk and a gh that only writes down what it was asked.
set -uo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.com GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.com
failed=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; else failed=1; echo "FAIL  $1 -> expected [$2], got [$3]"; fi; }

# A kit whose remote has only the tag v2.0.0, so that nothing here depends on what is released.
kit="$root/kit"
mkdir -p "$kit/scripts" "$root/work" "$root/bin"
cp "$here/raise-kit.sh" "$kit/scripts/"
echo "version = '2.0.0'" >"$kit/build.gradle"
git init -q -b master "$kit" && git -C "$kit" add -A && git -C "$kit" commit -qm kit && git -C "$kit" tag v2.0.0
git clone -q --bare "$kit" "$root/kit.git" && git -C "$kit" remote add origin "$root/kit.git"
printf '#!/usr/bin/env bash\necho "$PWD $*" >>"%s/asked"\necho https://example.com/pull/1\n' "$root" >"$root/bin/gh"
chmod +x "$root/bin/gh"
export PATH="$root/bin:$PATH"

service() {
  local path="$root/work/micronaut-$1-service"
  mkdir -p "$path/.github/workflows"
  printf "plugins {\n    id 'com.thinklab.%s' version '%s'\n    id 'other' version '1.0.0'\n}\n\nversion = '1.0.0'\n" "$2" "$3" >"$path/build.gradle"
  echo "    uses: fernan-89/micronaut-thinklab-service-kit/.github/workflows/service-ci.yml@v$3" >"$path/.github/workflows/ci.yml"
  git init -q -b master "$path" && git -C "$path" add -A && git -C "$path" commit -qm one
  git clone -q --bare "$path" "$root/$1.git" && git -C "$path" remote add origin "$root/$1.git"
}
service one mongodb-service 1.0.0
service two service 1.0.0
service current service 2.0.0
service edited service 1.0.0
echo "// mine" >>"$root/work/micronaut-edited-service/build.gradle"
mkdir "$root/work/micronaut-old-service" && echo "dependencies { }" >"$root/work/micronaut-old-service/build.gradle"
run() { "$kit/scripts/raise-kit.sh" --workspace "$root/work" "$@" 2>&1; }
in_one() { git -C "$root/work/micronaut-one-service" "$@"; }

check 'a version that is not released is refused' 'raise-kit: v3.0.0 is not released' "$(run --to 3.0.0)"
out=$(run --pull-requests micronaut-one-service)
check 'a pull request: one raised' '1 raised, 0 left as they were.' "$(tail -1 <<<"$out")"
check 'on its own branch, two lines, and the clone goes back to master' '2 files changed, 2 insertions(+), 2 deletions(-)/master/' \
  "$(git -C "$root/one.git" diff --shortstat master kit-2.0.0 | sed 's/^ //')/$(in_one branch --show-current)/$(in_one status --porcelain)"
check 'a draft, asked once' '1/1' "$(grep -c 'pulls -f title=build: the kit 2.0.0' "$root/asked")/$(grep -c 'draft=true' "$root/asked")"
check 'asked again, it opens no second one' 1 "$(run --pull-requests micronaut-one-service | grep -c 'already exists')"
out=$(run)
check 'every service: two raised, three left' '2 raised, 3 left as they were.' "$(tail -1 <<<"$out")"
check 'it says why' '1/1/1' "$(grep -c 'current.*already at 2.0.0' <<<"$out")/$(grep -c 'edited.*not committed' <<<"$out")/$(grep -c 'old.*does not use' <<<"$out")"
check 'only the kit is raised' "2.0.0 1.0.0 1.0.0" \
  "$(sed -nE "s/.*version (= )?'([0-9.]+)'/\2/p" "$root/work/micronaut-two-service/build.gradle" | xargs)"
check 'the CI too' v2.0.0 "$(sed -E 's/.*@//' "$root/work/micronaut-two-service/.github/workflows/ci.yml")"
check 'what was not committed stays' '1.0.0 // mine' \
  "$(sed -nE "s/.*thinklab.*version '([0-9.]+)'/\1/p" "$root/work/micronaut-edited-service/build.gradle") $(tail -1 "$root/work/micronaut-edited-service/build.gradle")"
exit $failed
