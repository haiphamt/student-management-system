#!/usr/bin/env bash
set -euo pipefail
: "${RAILWAY_TOKEN:?Set the production project token in GitHub Actions}"
stage="$(mktemp -d)"
git archive HEAD backend | tar -x -C "$stage"
cd "$stage"
previous=$(railway service status --service backend --json | jq -r .deploymentId)
railway up --service backend --detach --message "StudentAtlas ${GITHUB_SHA}"
for attempt in {1..60}; do
  info=$(railway service status --service backend --json)
  if [[ "$(jq -r .deploymentId <<< "$info")" != "$previous" ]]; then
    status=$(jq -r .status <<< "$info")
    echo "Backend: $status"
    case "$status" in
      SUCCESS) curl --retry 3 --max-time 40 -fsS https://backend-production-1da8ea1a.up.railway.app/health | grep -qx ok && exit 0 ;;
      FAILED|CRASHED|REMOVED|CANCELED) exit 1 ;;
    esac
  fi
  sleep 10
done
echo "Railway did not report a healthy replacement in time" >&2
exit 1
