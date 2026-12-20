# Releasing 2fa-app

This document covers the fork identity, versioning convention, and release validation for `bhodrolok/2fa-app`.

## Application identity

| Item | Value |
| --- | --- |
| Standard release flavor application ID | `io.github.bhodrolok.twofactorauthenticator` |
| Accrescent flavor application ID | `app.ninesevennine.twofactorauthenticator.accrescent` |
| Play flavor application ID | `app.ninesevennine.twofactorauthenticator.play` |
| Android/Kotlin namespace | `app.ninesevennine.twofactorauthenticator` (unchanged) |

Only the `standard` flavor is used for GitHub releases. Keep the Kotlin namespace unchanged to avoid renaming source packages and JNI/proguard references.

The application ID change means existing upstream installs (`app.ninesevennine.twofactorauthenticator`) cannot update to fork builds in place, and fork builds cannot update upstream installs in place. Users must export their accounts (`.2fa` or Aegis `.json`) before switching and import them into the fork. See the README installation section for the user-facing steps.

## Versioning

- `versionName` is semantic versioning: `MAJOR.MINOR.PATCH`, with an optional prerelease suffix `-beta.N`.
- Git release tags are `v<versionName>` (for example `v1.2.3` or `v1.3.0-beta.1`).
- `versionCode` must strictly increase for every published release. It is derived from the semantic version in `android/app/build.gradle.kts` as:

  ```text
  MAJOR * 100_000_000 + MINOR * 1_000_000 + PATCH * 1_000 + preRelease
  ```

  `preRelease` is `999` for a stable release and `N` for a `-beta.N` prerelease. Examples:

  | versionName | versionCode |
  | --- | --- |
  | `1.2.3` | `102003999` |
  | `1.2.4-beta.1` | `102004001` |
  | `1.2.4` | `102004999` |
  | `1.3.0-beta.1` | `103000001` |
  | `1.3.0` | `103000999` |

  Supported ranges are `MAJOR` 0-20, `MINOR` 0-99, `PATCH` 0-999, and beta `N` 1-998, keeping the result within Android's maximum `versionCode` of `2,100,000,000`. Numeric components must not have leading zeros.

The first fork release keeps the semantic equivalent of upstream `1.2sp3` as `1.2.3` (`versionCode` `102003999`, greater than the previous upstream code `10023003`).

Update `versionName` and `versionCode` together in `android/app/build.gradle.kts`. Do not reuse a tag or decrease `versionCode`.

## Validating a release tag

Run the validation script before building or publishing a release:

```sh
scripts/validate_release_tag.sh v1.2.3
```

In CI, the tag can be supplied through `GITHUB_REF_NAME` instead:

```sh
GITHUB_REF_NAME="$GITHUB_REF_NAME" scripts/validate_release_tag.sh
```

The script reads `versionName` and `versionCode` from `android/app/build.gradle.kts`, checks the semantic version format and versionCode encoding, and fails unless the tag is exactly `v<versionName>`. Each value must be a single literal assignment on its own line (an optional trailing `//` comment is allowed); computed or concatenated expressions, duplicate assignments, leading zeros, and oversized numeric components are rejected. A release workflow should run this check before building, signing, or publishing assets and fail on any mismatch.

Run the validator regression tests with:

```sh
scripts/test_validate_release_tag.sh
```

## Release assets and signing

- Release assets: `2fa-app-v<versionName>-arm64-v8a.apk` and `2fa-app-v<versionName>-arm64-v8a.apk.sha256` (sha256sum format: `<hex>  <filename>`).
- Release notes should include a short changelog, minimum Android 12 / API 31, `arm64-v8a`, the commit SHA, and the signing certificate SHA-256 fingerprint.
- Signing secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. Restrict them to the release environment and never expose them to pull request workflows.
- Keep the release keystore backed up securely. Future fork updates must be signed with the same key to install as updates.
