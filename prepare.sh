#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
# VentryGram uses a fixed Telegram Android revision so the integration checks are reproducible.
rev=6121048fa20114a8a44534ffad0758a5587be63d
[[ $# == 1 ]] || { echo 'Usage: ./prepare.sh /path/to/new-checkout' >&2; exit 2; }
checkout=$1
[[ ! -e "$checkout" ]] || { echo 'Destination already exists; refusing to overwrite' >&2; exit 2; }
# Only an immutable snapshot of upstream Git metadata, never the overlay or build tree.
cache=${MAKU_SOURCE_CACHE:-}
if [[ -n "$cache" && -f "$cache/HEAD" ]]; then
    mkdir "$checkout"
    cp -a "$cache" "$checkout/.git"
    git -C "$checkout" checkout --force --detach "$rev"
else
    git init "$checkout"
    git -C "$checkout" remote add origin https://github.com/TelegramMessenger/Telegram-Android.git
    git -C "$checkout" fetch --depth=1 origin "$rev"
    git -C "$checkout" checkout --detach FETCH_HEAD
fi
[[ $(git -C "$checkout" rev-parse HEAD) == "$rev" ]]
git -C "$checkout" submodule update --init --recursive --depth=1
git -C "$checkout" submodule foreach --quiet --recursive 'test "$(git rev-parse HEAD)" = "$sha1"'
if [[ -n "$cache" && ! -e "$cache" ]]; then
    cp -a "$checkout/.git" "$cache"
fi
python3 scripts/apply_overlay.py "$checkout"
