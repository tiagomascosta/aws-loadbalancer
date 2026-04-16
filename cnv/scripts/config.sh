#!/bin/bash
# Sourced by launch/install scripts. Loads repo-root .env (two levels up from this file).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

if [[ -f "$REPO_ROOT/.env" ]]; then
    set -a
    # shellcheck disable=SC1091
    source "$REPO_ROOT/.env"
    set +a
fi

export PATH="${HOME}/aws-cli-bin:${PATH}"

export AWS_DEFAULT_REGION="${AWS_DEFAULT_REGION:-eu-north-1}"
