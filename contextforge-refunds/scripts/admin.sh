# The bootstrap session is only for configuring this local lab.
gateway=http://127.0.0.1:4455/v1
token=$(
    sed -n 's/^CF_ADMIN_PASSWORD=//p' .env |
        jq -Rc '{email:"admin@example.com", password:.}' |
        curl -fsS --max-time 15 -H 'Content-Type: application/json' --data-binary @- \
            "$gateway/auth/email/login" |
        jq -er '.access_token | select(length > 0)'
)

admin() {
    local path=$1
    shift
    # Keep both the bearer token and the new users' passwords off the command line.
    curl -fsS --max-time 20 -H @<(printf 'Authorization: Bearer %s\n' "$token") \
        -H 'Content-Type: application/json' "$gateway$path" "$@"
}
