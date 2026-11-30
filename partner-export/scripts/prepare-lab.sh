#!/bin/sh
set -eu
umask 077
mkdir -p lab
chmod 700 lab
temp=$(mktemp -d lab/.prepare.XXXXXXXX)
trap 'rm -rf "$temp"' EXIT
trap 'exit 1' HUP INT TERM

# Install complete files without replacing a key created by an earlier or concurrent run.
install_new() {
    ln "$1" "$2" 2>/dev/null || test -f "$2"
}

prepare_pair() {
    name=$1
    shift
    private=lab/partner-$name-private.pem
    public=lab/partner-$name-public.pem
    if [ ! -f "$private" ]; then
        if [ -e "$public" ]; then
            echo "Missing $private for existing $public. Restore the original private key." >&2
            exit 1
        fi
        openssl genpkey -quiet "$@" -out "$temp/$name.key"
        install_new "$temp/$name.key" "$private"
    fi
    openssl pkey -in "$private" -pubout -out "$temp/$name.pub"
    install_new "$temp/$name.pub" "$public"
    if ! cmp -s "$temp/$name.pub" "$public"; then
        echo "Key pair mismatch for $name. Check $private and $public." >&2
        exit 1
    fi
}

prepare_pair rsa -algorithm RSA -pkeyopt rsa_keygen_bits:2048
prepare_pair mlkem -algorithm ML-KEM-768
printf 'part,revision\nMOTOR-17,3\n' > "$temp/design.csv"
install_new "$temp/design.csv" lab/design.csv
echo 'Lab ready in lab/'
