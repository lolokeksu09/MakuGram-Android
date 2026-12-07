#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
command -v gh >/dev/null || { echo 'Install GitHub CLI (Termux: pkg install gh git)' >&2; exit 2; }
gh auth status -h github.com
owner=$(gh api user --jq .login)
repo="$owner/MakuGram-Android"
if [[ -e .git ]]; then echo 'Existing Git worktree; refusing automatic setup.' >&2; exit 2; fi
if gh repo view "$repo" >/dev/null 2>&1; then echo "Repository already exists: $repo; refusing overwrite." >&2; exit 2; fi
git init -b main
if ! git var GIT_AUTHOR_IDENT >/dev/null 2>&1; then
    id=$(gh api user --jq .id)
    git config user.name "$owner"
    git config user.email "${id}+${owner}@users.noreply.github.com"
fi
git add .
git commit -m 'Bootstrap MakuGram Android port and verification workflow'
gh repo create "$repo" --private --source=. --remote=origin --push
printf 'Repository: https://github.com/%s\nActions: https://github.com/%s/actions\n' "$repo" "$repo"
