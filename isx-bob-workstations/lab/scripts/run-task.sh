#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case "${1:-}" in
    catalog) prompt=prompts/catalog-search.md; branch=feature/catalog-search ;;
    shipping) prompt=prompts/express-shipping.md; branch=feature/express-shipping ;;
    *) echo 'Usage: bash scripts/run-task.sh catalog|shipping' >&2; exit 2 ;;
esac
if [[ -n $(git status --porcelain) ]]; then
    echo 'Start from a clean lab checkout.' >&2
    exit 1
fi
git switch -c "$branch"
bob run --disable-mcp --disable-subagents --max-turns 20 --max-cost 1 \
    --format json < "$prompt"
./mvnw -B test
git add -u -- "src/main/java/com/mainthread/$1" "src/test/java/com/mainthread/$1"
git diff --cached --check
git -c user.name='Bob Lab' -c user.email='bob-lab@example.invalid' \
    commit -m "Implement $1 task in isolated Bob workstation"
