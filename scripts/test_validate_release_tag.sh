#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VALIDATOR="${REPO_ROOT}/scripts/validate_release_tag.sh"
TMP_ROOT="$(mktemp -d "${TMPDIR:-/tmp}/validate-release-tag-test.XXXXXX")"
trap 'rm -rf "${TMP_ROOT}"' EXIT

WORK="${TMP_ROOT}/case"
mkdir -p "${WORK}/scripts" "${WORK}/android/app"
cp "${VALIDATOR}" "${WORK}/scripts/validate_release_tag.sh"
chmod +x "${WORK}/scripts/validate_release_tag.sh"

passed=0
failed=0

write_build_file() {
    cat > "${WORK}/android/app/build.gradle.kts"
}

expect_exit() {
    local expected_status="$1"
    local description="$2"
    shift 2
    local output status
    set +e
    output="$(env -u GITHUB_REF_NAME "${WORK}/scripts/validate_release_tag.sh" "$@" 2>&1)"
    status=$?
    set -e

    if [[ "${status}" -eq "${expected_status}" ]]; then
        printf 'PASS: %s\n' "${description}"
        passed=$((passed + 1))
    else
        printf 'FAIL: %s (expected exit %s, got %s)\n' "${description}" "${expected_status}" "${status}"
        printf '  output: %s\n' "${output}"
        failed=$((failed + 1))
    fi
}

expect_env_exit() {
    local expected_status="$1"
    local description="$2"
    local env_value="$3"
    shift 3
    local output status
    set +e
    output="$(GITHUB_REF_NAME="${env_value}" "${WORK}/scripts/validate_release_tag.sh" "$@" 2>&1)"
    status=$?
    set -e

    if [[ "${status}" -eq "${expected_status}" ]]; then
        printf 'PASS: %s\n' "${description}"
        passed=$((passed + 1))
    else
        printf 'FAIL: %s (expected exit %s, got %s)\n' "${description}" "${expected_status}" "${status}"
        printf '  output: %s\n' "${output}"
        failed=$((failed + 1))
    fi
}

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.3"
    }
}
EOF
expect_exit 0 "stable release accepted" v1.2.3
expect_env_exit 0 "GITHUB_REF_NAME accepted" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999 // stable release
        versionName = "1.2.3" // fork release
    }
}
EOF
expect_exit 0 "trailing // comments accepted" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 103000001
        versionName = "1.3.0-beta.1"
    }
}
EOF
expect_exit 0 "beta release accepted" v1.3.0-beta.1

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.3"
    }
}
EOF
expect_exit 1 "mismatched stable tag rejected" v1.2.2

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 103000001
        versionName = "1.3.0-beta.1"
    }
}
EOF
expect_exit 1 "mismatched beta tag rejected" v1.3.0

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "01.2.3"
    }
}
EOF
expect_exit 1 "leading zero in major rejected" v01.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.02.3"
    }
}
EOF
expect_exit 1 "leading zero in minor rejected" v1.02.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.03"
    }
}
EOF
expect_exit 1 "leading zero in patch rejected" v1.2.03

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003001
        versionName = "1.2.3-beta.01"
    }
}
EOF
expect_exit 1 "leading zero in beta rejected" v1.2.3-beta.01

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "18446744073709551617.2.3"
    }
}
EOF
expect_exit 1 "overflowing major rejected" v18446744073709551617.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.100.0"
    }
}
EOF
expect_exit 1 "oversized minor rejected" v1.100.0

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.1000"
    }
}
EOF
expect_exit 1 "oversized patch rejected" v1.2.1000

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.3-beta.999"
    }
}
EOF
expect_exit 1 "oversized beta rejected" v1.2.3-beta.999

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "21.0.0"
    }
}
EOF
expect_exit 1 "major above 20 rejected" v21.0.0

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 10023003
        versionName = "1.2.3"
    }
}
EOF
expect_exit 1 "mismatched versionCode rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 103000999
        versionName = "1.3.0-beta.1"
    }
}
EOF
expect_exit 1 "beta versionCode mismatch rejected" v1.3.0-beta.1

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.3" + "-beta.1"
    }
}
EOF
expect_exit 1 "concatenated versionName expression rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = getVersionName()
    }
}
EOF
expect_exit 1 "non-literal versionName rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.3"
        versionName = "1.2.4"
    }
}
EOF
expect_exit 1 "multiple versionName assignments rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionCode = 102003998
        versionName = "1.2.3"
    }
}
EOF
expect_exit 1 "multiple versionCode assignments rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
    }
}
EOF
expect_exit 1 "missing versionName rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionName = "1.2.3"
    }
}
EOF
expect_exit 1 "missing versionCode rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 100000000 + 2000000 + 3000 + 999
        versionName = "1.2.3"
    }
}
EOF
expect_exit 1 "non-literal versionCode rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName += "1.2.3"
    }
}
EOF
expect_exit 1 "compound versionName assignment rejected" v1.2.3

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2"
    }
}
EOF
expect_exit 1 "malformed semver rejected" v1.2

write_build_file <<'EOF'
android {
    defaultConfig {
        versionCode = 102003999
        versionName = "1.2.3"
    }
}
EOF
expect_exit 2 "missing tag argument rejected"

if [[ "${failed}" -ne 0 ]]; then
    printf '%s test(s) failed, %s passed\n' "${failed}" "${passed}" >&2
    exit 1
fi

printf 'All %s tests passed\n' "${passed}"
