#!/bin/sh
# Makes the key that SomiMusic's releases are signed with, and gives it to
# GitHub, where the Release workflow uses it:
#
#   tools/signing-key.sh
#
# Run it once, on your own computer. It needs keytool, which comes with any JDK,
# and GitHub's command line, signed in with `gh auth login`.
set -eu
cd "$(dirname "$0")/.."
store=somimusic-release.jks

for tool in keytool gh openssl; do
  command -v "$tool" > /dev/null || { echo "$tool is missing. Install it and run this again." >&2; exit 1; }
done
if [ -e "$store" ] || [ -e keystore.properties ]; then
  echo "There is a key here already: $store and keystore.properties. A second one could not update what the first has signed." >&2
  exit 1
fi
repository=$(gh repo view "$(git remote get-url origin)" --json nameWithOwner --jq .nameWithOwner)
if gh secret list --repo "$repository" | grep -q '^KEYSTORE_BASE64'; then
  echo "$repository has a key already. Use the file that it was made from." >&2
  exit 1
fi

umask 077
password=$(openssl rand -hex 24)
export password
keytool -genkeypair -keystore "$store" -storetype PKCS12 -storepass:env password \
  -alias somimusic -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Mahmoud Almasi, O=SomiMusic"

cat > keystore.properties << END
storeFile=$store
storePassword=$password
keyAlias=somimusic
keyPassword=$password
END

base64 < "$store" | tr -d '\n' | gh secret set KEYSTORE_BASE64 --repo "$repository"
printf %s "$password" | gh secret set KEYSTORE_PASSWORD --repo "$repository"
printf %s somimusic | gh secret set KEY_ALIAS --repo "$repository"
printf %s "$password" | gh secret set KEY_PASSWORD --repo "$repository"

echo
echo "Done. Keep a copy of $store and keystore.properties somewhere safe, and out"
echo "of the repository: without them, nobody can ever update the app."
echo
echo "The key's fingerprints. party-worker/wrangler.toml takes the second, Google's console the first:"
keytool -list -v -keystore "$store" -storepass:env password -alias somimusic |
  sed -n 's/^.*SHA1: /  SHA-1    /p; s/^.*SHA256: /  SHA-256  /p'
