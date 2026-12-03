#!/usr/bin/env bash
# Report how far an upstream ref diverges and which files conflict,
# without touching the working tree.
#
# Usage: bash scripts/upstream-merge-check.sh [upstream-ref] [base-ref]
#   upstream-ref default: origin/main
#   base-ref     default: HEAD
set -euo pipefail

UPSTREAM_REF="${1:-origin/main}"
BASE_REF="${2:-HEAD}"

echo "base:     ${BASE_REF}"
echo "upstream: ${UPSTREAM_REF}"
echo "ahead:  $(git rev-list --count "${BASE_REF}..${UPSTREAM_REF}") commits"
echo "behind: $(git rev-list --count "${UPSTREAM_REF}..${BASE_REF}") commits"
echo

# New-form merge-tree prints conflict messages with paths; parse both
# content conflicts ("Merge conflict in <path>") and modify/delete ones.
OUT="$(git merge-tree --write-tree "${BASE_REF}" "${UPSTREAM_REF}" 2>/dev/null || true)"
CONFLICTS="$(
    printf '%s\n' "${OUT}" \
        | sed -n 's/^.*Merge conflict in //p' \
        | sort -u
)"
EXTRA="$(
    printf '%s\n' "${OUT}" \
        | sed -n 's/^CONFLICT ([^)]*): \([^ ]*\).*/\1/p' \
        | grep -v '^$' | grep -v '^Merge$' | sort -u || true
)"
CONFLICTS="$(printf '%s\n%s\n' "${CONFLICTS}" "${EXTRA}" | sed '/^$/d' | sort -u)"

if [ -z "${CONFLICTS}" ]; then
    echo "no conflicts"
    exit 0
fi

echo "conflicting files: $(printf '%s\n' "${CONFLICTS}" | wc -l | tr -d ' ')"
echo
printf '%s\n' "${CONFLICTS}" | sed 's#/[^/]*$##' | sort | uniq -c | sort -rn | head -30
