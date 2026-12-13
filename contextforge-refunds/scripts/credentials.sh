#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

demo_password() {
    # Separate each byte so random triples such as abc or 321 cannot fail the gateway policy.
    openssl rand -hex 16 | sed -E 's/(..)/\1!/g'
}

if [[ ! -f .env ]]; then
    umask 077
    jwt=$(openssl rand -hex 32)
    encryption=$(openssl rand -hex 32)
    admin=$(demo_password)
    user=$(demo_password)
    reviewer=$(demo_password)
    operator=$(demo_password)
    {
        printf 'CF_JWT_SECRET=%s\nCF_AUTH_SECRET=%s\n' "$jwt" "$encryption"
        printf 'CF_ADMIN_PASSWORD=Aa7!%s\nCF_USER_PASSWORD=Aa7!%s\n' "$admin" "$user"
        printf 'REVIEWER_PASSWORD=Aa7!%s\nOPERATOR_PASSWORD=Aa7!%s\n' "$reviewer" "$operator"
    } > .env
fi
