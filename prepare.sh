#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
rev=7606ec2c479e52973bb7f6bee76ce30dfa925370
[[ $# == 1 ]] || { echo 'Usage: ./prepare.sh /path/to/new-checkout' >&2; exit 2; }
checkout=$1
[[ ! -e "$checkout" ]] || { echo 'Destination already exists; refusing to overwrite' >&2; exit 2; }
git init "$checkout"
git -C "$checkout" remote add origin https://github.com/TelegramMessenger/Telegram-Android.git
git -C "$checkout" fetch --depth=1 origin "$rev"
git -C "$checkout" checkout --detach FETCH_HEAD
[[ $(git -C "$checkout" rev-parse HEAD) == "$rev" ]]
git -C "$checkout" submodule update --init --recursive --depth=1
python3 scripts/apply_overlay.py "$checkout"
