#!/bin/sh
# Takes over a newer version of BitChord, the project SomiMusic began as:
#
#   tools/merge-bitchord.sh [tag, branch or commit] [repository]
#
# SomiMusic's code has names of its own, so Git can't compare the two directly.
# This puts BitChord's version under those names first, as a commit that follows
# the last one taken over the same way, and merges that. Conflicts are then only
# where SomiMusic really differs.
set -eu

version=${1:-main}
repository=${2:-https://github.com/kushagrasinghx/BitChord.git}
cd "$(dirname "$0")/.."
root=$PWD

git fetch "$repository" "$version"
theirs=$(git rev-parse FETCH_HEAD)
last=$(git log -1 --format=%H --grep="^BitChord .* under SomiMusic's names\$")

work=$(mktemp -d)
trap 'git worktree remove --force "$work"' EXIT
git worktree add --quiet --detach "$work" "$last"
cd "$work"
git read-tree -u --reset "$theirs"
python3 "$root/tools/rename-bitchord.py"
git add --all
if git diff --cached --quiet; then
  echo "SomiMusic has all of BitChord $version already."
  exit
fi
renamed=$(git commit-tree "$(git write-tree)" -p "$last" -p "$theirs" -m "BitChord $version under SomiMusic's names")
cd "$root"
git merge --no-commit "$renamed"
