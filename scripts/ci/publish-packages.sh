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
cp dist/myhealthapp-debug.apk "$staging/myhealthapp-debug.apk"
cp dist/myhealthapp-release-unsigned.apk "$staging/myhealthapp-release-unsigned.apk"
(
  cd "$staging"
  sha256sum ./*.apk > SHA256SUMS
)
for filename in myhealthapp-debug.apk myhealthapp-release-unsigned.apk SHA256SUMS; do
  curl --fail-with-body --silent --show-error --connect-timeout 20 --max-time 300 \
    --header "Authorization: token ${PACKAGES_TOKEN}" \
    --upload-file "$staging/$filename" "$destination/$filename"
done
printf 'Published myhealthapp-android %s\n' "$version"
