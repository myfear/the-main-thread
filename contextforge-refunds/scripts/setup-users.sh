#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/admin.sh

create_user() {
    local name=$1 password_key=$2 permission=$3 email="$1@example.com" role_id
    if ! admin /auth/email/admin/users | jq -e --arg email "$email" 'any(.[]; .email == $email)' >/dev/null; then
        sed -n "s/^$password_key=//p" .env |
            jq -Rc --arg email "$email" '{email:$email, password:., is_admin:false, password_change_required:false}' |
            admin /auth/email/admin/users --data-binary @- >/dev/null
    fi

    role_id=$(admin /rbac/roles | jq -r --arg name "$name" '.[] | select(.name == $name) | .id')
    if [[ -z "$role_id" ]]; then
        role_id=$(admin /rbac/roles -d "$(jq -nc --arg name "$name" --arg permission "$permission" \
            '{name:$name, scope:"global", permissions:["servers.use","tools.read",$permission]}')" | jq -er .id)
    fi
    if ! admin "/rbac/users/$email/roles" | jq -e --arg id "$role_id" 'any(.[]; .role_id == $id)' >/dev/null; then
        admin "/rbac/users/$email/roles" -d "{\"role_id\":\"$role_id\",\"scope\":\"global\"}" >/dev/null
    fi
    echo "$email has role $name"
}

create_user reviewer REVIEWER_PASSWORD tools.preview
create_user operator OPERATOR_PASSWORD tools.execute
