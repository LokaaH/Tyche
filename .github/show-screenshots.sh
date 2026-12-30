#!/bin/bash
# Prints the screenshots named in the pushed commit's "Show:" line to the log, each as one base64 line.
set -feuo pipefail
commit=HEAD
if git rev-parse -q --verify HEAD^2 >/dev/null && [ "${GITHUB_EVENT_NAME:-}" = pull_request ]; then commit=HEAD^2; fi
names=$(git log -1 --format=%B "$commit" | sed -n 's/^Show: *//p')
for name in $names; do
    case $name in *[!A-Za-z0-9_-]*) echo "Not a screenshot name: $name"; continue ;; esac
    # Fabric puts a number in front of the name.
    find . -path '*/screenshots/*' -name "*$name.png" | sort | while read -r file; do
        echo "SCREENSHOT $(basename "$file") $(base64 -w 0 "$file")"
    done
done
