#!/usr/bin/env bash
# Genera automáticamente el manifiesto oficial version.json para el verificador de actualizaciones
# de NextTools usando la fuente única de versión en app/build.gradle.kts y el changelog en español.
set -euo pipefail

OUTPUT_FILE="${1:-app/build/outputs/apk/release/version.json}"
EDITION="${2:-power}" # power | standard
APK_PATH="${3:-app/build/outputs/apk/release/app-release.apk}"
APK_SHA256="${4:-}"
CERT_SHA256="${5:-}"
RELEASE_TAG="${6:-}"
REPO_SLUG="${GITHUB_REPOSITORY:-sthanfv/NextTools}"

VERSION_CODE="$(grep -E '^[[:space:]]*versionCode[[:space:]]*=' app/build.gradle.kts | head -n1 | tr -dc '0-9')"
VERSION_NAME="$(grep -E '^[[:space:]]*versionName[[:space:]]*=' app/build.gradle.kts | head -n1 | sed -E 's/.*"([^"]+)".*/\1/')"

if [ -z "$VERSION_CODE" ] || [ -z "$VERSION_NAME" ]; then
  echo "Error: no se pudo leer versionCode o versionName desde app/build.gradle.kts." >&2
  exit 1
fi

if [ -z "$RELEASE_TAG" ]; then
  RELEASE_TAG="v${VERSION_NAME}"
fi

if [ -z "$APK_SHA256" ] && [ -f "$APK_PATH" ]; then
  APK_SHA256="$(sha256sum "$APK_PATH" | awk '{print $1}')"
fi

SIZE_BYTES=0
if [ -f "$APK_PATH" ]; then
  SIZE_BYTES="$(wc -c < "$APK_PATH" | tr -d '[:space:]')"
fi

APK_ASSET_NAME="NextTools-R8-instalable.apk"
if [ "$EDITION" = "standard" ]; then
  APK_ASSET_NAME="NextTools-Estandar-R8-instalable.apk"
fi

CHANGELOG_FILE="fastlane/metadata/android/es-ES/changelogs/${VERSION_CODE}.txt"

python3 - "$OUTPUT_FILE" "$VERSION_CODE" "$VERSION_NAME" "$RELEASE_TAG" "$REPO_SLUG" "$EDITION" "$APK_ASSET_NAME" "$APK_SHA256" "$SIZE_BYTES" "$CERT_SHA256" "$CHANGELOG_FILE" <<'PY'
import datetime
import json
import os
import sys

(
    output_file,
    version_code,
    version_name,
    release_tag,
    repo_slug,
    edition,
    apk_asset_name,
    apk_sha256,
    size_bytes,
    cert_sha256,
    changelog_file,
) = sys.argv[1:12]

notes = []
if os.path.isfile(changelog_file):
    with open(changelog_file, "r", encoding="utf-8") as fh:
        for raw in fh:
            line = raw.strip().lstrip("-*• ").strip()
            if line:
                notes.append(line[:180])
                if len(notes) >= 6:
                    break

download_url = f"https://github.com/{repo_slug}/releases/download/{release_tag}/{apk_asset_name}"
release_url = f"https://github.com/{repo_slug}/releases/tag/{release_tag}"

variant_entry = {
    "apkUrl": download_url,
    "sha256": apk_sha256.strip().lower(),
    "sizeBytes": int(size_bytes),
    "certSha256": cert_sha256.strip().lower(),
}

manifest = {
    "versionCode": int(version_code),
    "versionName": version_name,
    "releaseTag": release_tag,
    "publishedAt": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "releasePageUrl": release_url,
    "changelogEs": notes,
    "variants": {
        edition: variant_entry,
    },
}

os.makedirs(os.path.dirname(os.path.abspath(output_file)), exist_ok=True)
with open(output_file, "w", encoding="utf-8") as fh:
    json.dump(manifest, fh, ensure_ascii=False, indent=2)
    fh.write("\n")

print(f"Manifiesto de actualización generado en {output_file} ({release_tag} / build {version_code}).")
PY
