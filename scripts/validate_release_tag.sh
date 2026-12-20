#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD_FILE="${ROOT}/android/app/build.gradle.kts"
TAG="${1:-${GITHUB_REF_NAME:-}}"

if [[ -z "${TAG}" ]]; then
    echo "usage: $0 <tag> (or set GITHUB_REF_NAME)" >&2
    exit 2
fi

if [[ ! -f "${BUILD_FILE}" ]]; then
    echo "error: build file not found: ${BUILD_FILE}" >&2
    exit 1
fi

extract_assignment_line() {
    local name="$1"
    local pattern="^[[:space:]]*${name}[[:space:]]*[+]?="
    local matches count line
    matches="$(grep -nE "${pattern}" "${BUILD_FILE}" || true)"

    if [[ -z "${matches}" ]]; then
        echo "error: missing ${name} assignment in ${BUILD_FILE}" >&2
        return 1
    fi

    count="$(printf '%s\n' "${matches}" | wc -l | tr -d '[:space:]')"
    if [[ "${count}" -ne 1 ]]; then
        echo "error: expected exactly one ${name} assignment in ${BUILD_FILE}, found ${count}" >&2
        return 1
    fi

    line="${matches#*:}"
    printf '%s\n' "${line}"
}

version_name_line="$(extract_assignment_line "versionName")" || exit 1
if [[ ! "${version_name_line}" =~ ^[[:space:]]*versionName[[:space:]]*=[[:space:]]*\"([^\"]*)\"[[:space:]]*(//.*)?$ ]]; then
    echo "error: versionName must be a single string literal assignment (found: ${version_name_line})" >&2
    exit 1
fi
version_name="${BASH_REMATCH[1]}"

version_code_line="$(extract_assignment_line "versionCode")" || exit 1
if [[ ! "${version_code_line}" =~ ^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+)[[:space:]]*(//.*)?$ ]]; then
    echo "error: versionCode must be a single integer literal assignment (found: ${version_code_line})" >&2
    exit 1
fi
version_code="${BASH_REMATCH[1]}"

if [[ ! "${version_name}" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)(-beta\.([0-9]+))?$ ]]; then
    echo "error: versionName '${version_name}' is not MAJOR.MINOR.PATCH or MAJOR.MINOR.PATCH-beta.N" >&2
    exit 1
fi

major="${BASH_REMATCH[1]}"
minor="${BASH_REMATCH[2]}"
patch="${BASH_REMATCH[3]}"
beta="${BASH_REMATCH[5]:-}"

# Reject oversized components before Bash arithmetic can overflow.
if (( ${#major} > 2 || ${#minor} > 2 || ${#patch} > 3 )); then
    echo "error: versionName '${version_name}' exceeds supported digit lengths (major <= 2 digits, minor <= 2 digits, patch <= 3 digits)" >&2
    exit 1
fi
if [[ -n "${beta}" && ${#beta} -gt 3 ]]; then
    echo "error: beta number '${beta}' exceeds 3 digits" >&2
    exit 1
fi

if [[ "${major}" =~ ^0[0-9]+$ || "${minor}" =~ ^0[0-9]+$ || "${patch}" =~ ^0[0-9]+$ ]]; then
    echo "error: versionName '${version_name}' has a leading zero" >&2
    exit 1
fi
if [[ -n "${beta}" && "${beta}" =~ ^0[0-9]+$ ]]; then
    echo "error: beta number '${beta}' has a leading zero" >&2
    exit 1
fi

if (( major > 20 || minor > 99 || patch > 999 )); then
    echo "error: versionName '${version_name}' exceeds supported versionCode ranges (major <= 20, minor <= 99, patch <= 999)" >&2
    exit 1
fi

if [[ -n "${beta}" ]]; then
    if (( beta < 1 || beta > 998 )); then
        echo "error: beta number '${beta}' must be between 1 and 998" >&2
        exit 1
    fi
    pre_release="${beta}"
else
    pre_release=999
fi

expected_code=$(( major * 100000000 + minor * 1000000 + patch * 1000 + pre_release ))

if [[ "${version_code}" != "${expected_code}" ]]; then
    echo "error: versionCode ${version_code} does not match expected ${expected_code} for versionName ${version_name}" >&2
    exit 1
fi

expected_tag="v${version_name}"

if [[ "${TAG}" != "${expected_tag}" ]]; then
    echo "error: release tag '${TAG}' does not match expected '${expected_tag}'" >&2
    exit 1
fi

echo "ok: tag ${TAG} matches versionName ${version_name} (versionCode ${version_code})"
