#!/usr/bin/env bash
# Full API 37 acceptance. Never accept a boot-only run for an app build.
set -euo pipefail
[[ $# == 0 && -f candidate/BUILD_METADATA.json && -f preview/BUILD_METADATA.json ]]
exec bash scripts/api37_image.sh
