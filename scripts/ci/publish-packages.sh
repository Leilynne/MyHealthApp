#!/usr/bin/env bash
set -euo pipefail

: "${FORGEJO_SERVER_URL:?Forgejo server URL is required}"
: "${FORGEJO_REPOSITORY_OWNER:?Package owner is required}"
: "${CI_COMMIT_SHA:?Commit SHA is required}"
: "${CI_RUN_NUMBER:?Run number is required}"
: "${CI_RUN_ATTEMPT:?Run attempt is required}"
: "${PACKAGES_TOKEN:?Set the PACKAGES_TOKEN Actions secret with write:package scope}"

# Each retry gets a new version: Generic Packages reject duplicate filenames.
version="master-${CI_COMMIT_SHA}-${CI_RUN_NUMBER}-${CI_RUN_ATTEMPT}"
destination="${FORGEJO_SERVER_URL%/}/api/packages/${FORGEJO_REPOSITORY_OWNER}/generic/myhealthapp-android/${version}"
staging=$(mktemp -d)
trap 'rm -rf "$staging"' EXIT
python3 scripts/ci/release_apk.py check-report dist/myhealthapp-release.apk \
  infra/ci/release-signing.json dist/release-verification.json
cp dist/myhealthapp-debug.apk "$staging/myhealthapp-debug.apk"
cp dist/myhealthapp-release.apk "$staging/myhealthapp-release.apk"
cp dist/release-verification.json "$staging/release-verification.json"
(
  cd "$staging"
  sha256sum ./*.apk > SHA256SUMS
)
for filename in myhealthapp-debug.apk myhealthapp-release.apk SHA256SUMS release-verification.json; do
  curl --fail-with-body --silent --show-error --connect-timeout 20 --max-time 300 \
    --header "Authorization: token ${PACKAGES_TOKEN}" \
    --upload-file "$staging/$filename" "$destination/$filename"
done
printf 'Published myhealthapp-android %s\n' "$version"
