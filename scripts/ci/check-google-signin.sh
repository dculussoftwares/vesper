#!/usr/bin/env bash
# Fails when Google sign-in cannot work in the build about to be released. Run after fetch-google-services.sh.
#   1. google-services.json has a web OAuth client (client_type 3): it becomes `default_web_client_id`, which the
#      app needs to ask for a Google ID token. Missing = the Google provider is not set up (docs/INFRASTRUCTURE.md).
#   2. If KEYSTORE_FILE/KEY_ALIAS/KEYSTORE_PASS are set: the upload key's SHA-1 has an Android OAuth client for the
#      file's package in google-services.json, i.e. its fingerprint is in infra/gcp/terraform.tfvars. Otherwise Google
#      sign-in fails with "no credentials available" in every build signed with that key.
#   3. Each file holds only its own app's client with one API key, and no two files share a key. The keys are
#      restricted per package, and the build takes the first one: a wrong one makes every Firebase call fail with 403.
# Usage: check-google-signin.sh [google-services.json ...]   (default: app/ and kids/)
# Only public values are printed (certificate fingerprints); API keys are compared, never printed, never the keystore or its passwords.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
if [ "$#" -eq 0 ]; then set -- "$root/app/google-services.json" "$root/kids/google-services.json"; fi
fail=0

sha1=""
if [ -n "${KEYSTORE_FILE:-}" ]; then
  sha1="$(keytool -list -v -keystore "$KEYSTORE_FILE" -alias "$KEY_ALIAS" -storepass:env KEYSTORE_PASS 2> /dev/null |
    awk -F': ' '/SHA1:/ {print $2; exit}' | tr -d ':' | tr 'A-F' 'a-f')"
  if [ -z "$sha1" ]; then
    echo "::error title=Google sign-in::Could not read the upload key fingerprint."
    exit 1
  fi
fi

keys=""
for cfg in "$@"; do
  if ! jq -e '(.client | length == 1) and (.client[0].api_key | length == 1) and (.client[0].api_key[0].current_key | type == "string" and length > 0)' "$cfg" > /dev/null; then
    echo "::error title=Firebase config::$cfg must hold exactly one client with one API key (see the google_services_json output in infra/gcp/outputs.tf). Apply infra, then re-run."
    fail=1
  fi
  keys+="$(jq -r '.client[0].api_key[0].current_key' "$cfg")"$'\n'
  if ! jq -e '[.client[]?.oauth_client[]? | select(.client_type == 3)] | length > 0' "$cfg" > /dev/null; then
    echo "::error title=Google sign-in::$cfg has no web OAuth client. Set GOOGLE_OAUTH_WEB_CLIENT_ID/SECRET and re-run infra (docs/INFRASTRUCTURE.md)."
    fail=1
  fi
  [ -n "$sha1" ] || continue
  # The Android OAuth client is keyed by package name AND certificate, so match both.
  pkg="$(jq -r '.client[0].client_info.android_client_info.package_name' "$cfg")"
  if jq -e --arg h "$sha1" --arg p "$pkg" '[.client[]?.oauth_client[]? | select(.client_type == 1 and .android_info.certificate_hash == $h and .android_info.package_name == $p)] | length > 0' "$cfg" > /dev/null; then
    echo "$pkg: upload key SHA-1 $sha1 is registered."
  else
    echo "::error title=Google sign-in::The upload key (SHA-1 $sha1) is not registered for $pkg. Add it to sha1_fingerprints in infra/gcp/terraform.tfvars and merge, then re-run."
    fail=1
  fi
done
if [ -n "$(printf '%s' "$keys" | sort | uniq -d)" ]; then
  echo "::error title=Firebase config::Two apps share one API key. Each app needs the key restricted to its own package."
  fail=1
fi
exit "$fail"
