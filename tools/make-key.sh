#!/bin/bash
# Makes the key that signs the APK. Once: every update must be signed with the same one.
#
#     tools/make-key.sh <keystore> "<name on the certificate>"
#
# The password is made at random and goes straight into the Keychain of this Mac, where
# tools/package.sh finds it. Nobody has to think of one, type it or see it. To read it, open
# Keychain Access and look for "Bridge signing key".
#
# Keep a copy of the keystore and of that password somewhere else. See docs/decisions.md, "How it
# reaches other people".
set -euo pipefail

item="Bridge signing key"
usage="usage: tools/make-key.sh <keystore> \"<name on the certificate>\""
keystore="${1:?$usage}"
name="${2:?$usage}"

[ ! -e "$keystore" ] || { echo "There is already a file at $keystore" >&2; exit 1; }
if security find-generic-password -s "$item" > /dev/null 2>&1; then
    echo "The Keychain already has a \"$item\". Remove it there first if it is of no use." >&2
    exit 1
fi

# In the Keychain before the key exists, so that a key is never left without its password.
BRIDGE_KEY_PASSWORD="$(openssl rand -hex 20)"
export BRIDGE_KEY_PASSWORD
security add-generic-password -a "$USER" -s "$item" -w "$BRIDGE_KEY_PASSWORD"
if ! keytool -genkeypair -keystore "$keystore" -storepass:env BRIDGE_KEY_PASSWORD -alias bridge \
    -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=$name"; then
    security delete-generic-password -s "$item" > /dev/null 2>&1 || true
    rm -f "$keystore"
    exit 1
fi
chmod 600 "$keystore"

echo "The key is at $keystore"
echo "Its password is in the Keychain of this Mac, as \"$item\"."
