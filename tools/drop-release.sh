#!/usr/bin/env bash
# Publishes the current version as a GitHub release, from a build signed on this machine.
#
#   tools/drop-release.sh
#
# 1. Builds the signed release APK (./gradlew assembleRelease; set the ZENITH_KEYSTORE variables
#    to sign with the release key, see docs/Releasing.md).
# 2. Force-pushes it to the apk-drop branch with its version, the current main commit and the
#    line-number map that crash reports need (see docs/Fixing-problems.md).
# 3. The "Publish APK" workflow on that branch creates the release v<version> with the changelog
#    section as notes, then rebuilds the website.
#
# Run it after the version bump is pushed to main. A version that already has a release is skipped.
set -euo pipefail
cd "$(dirname "$0")/.."
version=$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
commit=$(git rev-parse HEAD)
./gradlew -q assembleRelease
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/release" "$work/.github/workflows"
cp app/build/outputs/apk/release/app-release.apk "$work/release/Zenith-$version.apk"
gzip -9 -c app/build/outputs/mapping/release/mapping.txt > "$work/release/Zenith-$version-mapping.txt.gz"
echo "$version" > "$work/release/version.txt"
echo "$commit" > "$work/release/commit.txt"
cp .github/workflows/publish-apk.yml "$work/.github/workflows/publish-apk.yml"
remote=$(git remote get-url origin)
(
  cd "$work"
  git init -q -b apk-drop
  git -c user.name="$(git -C "$OLDPWD" config user.name)" -c user.email="$(git -C "$OLDPWD" config user.email)" \
    commit -q --allow-empty -m "Zenith $version" 2>/dev/null || true
  git add -A
  git -c user.name="$(git -C "$OLDPWD" config user.name)" -c user.email="$(git -C "$OLDPWD" config user.email)" \
    commit -q --amend -m "Zenith $version (built from $commit)"
  git push -q -f "$remote" apk-drop:apk-drop
)
echo "Pushed Zenith $version to apk-drop; the Publish APK workflow will release it."
