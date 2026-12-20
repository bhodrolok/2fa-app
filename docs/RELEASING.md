# Releasing 2fa-app

`.github/workflows/release.yml` is manual only (`workflow_dispatch`; there are
no tag push, branch push, or pull request triggers). It builds, signs and
verifies the standard ARM64 release APK. By default it runs a rehearsal from
`main`; when explicitly requested with `create_draft=true` on an existing
validated `v*` tag, it creates a **draft** GitHub Release. The workflow never
publishes a release. Publication is always a separate manual step after the
draft has been tested on an Android 12 device.

The workflow is split into three jobs on separate fresh hosted runners:

1. **`build`** (`contents: read`, no signing secrets): validates the selected
   ref/tag and version, installs the toolchains, runs the repository build
   scripts, builds the unsigned aligned `standard` APK and uploads it as a
   1-day artifact.
2. **`sign`** (`needs: build`, `environment: release`, `contents: read`): a fresh
   runner with no checkout and no repository build scripts, Gradle or Cargo. It
   downloads the unsigned artifact, checks signing configuration, decodes the
   keystore from the protected environment secrets, signs, verifies the APK,
   generates the SHA256 assets and uploads the signed assets artifact
   (`retention-days: 1`). For rehearsals this signed artifact is the rehearsal
   artifact; when `create_draft` is true it is the input for the draft release.
   It never creates or publishes a release.
3. **`release`** (`needs: [build, sign]`, manual `workflow_dispatch` on a
   validated `v*` tag with `create_draft=true` only, `contents: write`, no
   signing secrets): downloads the signed assets artifact, explicitly checks
   that no release or draft already exists for the tag, then creates the draft
   GitHub Release. It never publishes the release.

The build job uses the existing build scripts unchanged:

- `./build_appcore.sh` builds `libappcore.so` for `aarch64-linux-android`.
- `./build_android.sh standard apk` builds and zipaligns the unsigned
  `standard` release APK.

## Triggers and inputs

Only `workflow_dispatch` can start the workflow. Pushing commits or tags,
opening pull requests, and merging to `main` do not start it.

| Input | Type | Default | Purpose |
| --- | --- | --- | --- |
| `version` | string | empty | Optional version assertion (`MAJOR.MINOR.PATCH[-beta.N]`, with or without a leading `v`). It must match `versionName` in `android/app/build.gradle.kts`; on a tag it must also match the selected tag. When omitted, the configured `versionName` is used. |
| `create_draft` | boolean | `false` | Explicitly creates a **draft** GitHub Release. It is accepted only when the selected ref is an existing validated `v*` tag; `true` on any branch or other non-tag ref is rejected. |

The workflow always validates the selected ref before building:

| Selected ref | `create_draft` | Result |
| --- | --- | --- |
| `main` branch | `false` (default) | Rehearsal: runs `build` and `sign`, uploads the signed artifact, skips `release`. |
| `main` branch | `true` | Rejected: `create_draft=true` requires a `v*` tag. |
| Any other branch | `false` | Rejected: rehearsals must run from `main`. |
| Any other branch | `true` | Rejected: `create_draft=true` requires a `v*` tag, and rehearsals must run from `main`. |
| Existing `v*` tag matching the Gradle version | `false` | Rehearsal on that tag: runs `build` and `sign`, skips `release`. |
| Existing `v*` tag matching the Gradle version | `true` | Runs `build`, `sign`, then `release`, which creates a draft GitHub Release. |
| Other tag or mismatched tag | any value | Rejected by tag and version validation (`scripts/validate_release_tag.sh`). |

The workflow checks `github.ref_type` and `github.ref_name`, rejects non-tag
refs when `create_draft=true`, and runs `scripts/validate_release_tag.sh` before
any build or signing step. The workflow itself never creates a Git tag; create
the tag first and then select that existing tag for a manual run. It also never
publishes a release.

GitHub Actions runs the workflow file at the selected ref. A tag must therefore
point to a commit that already contains this manual-only workflow. An older tag
or commit uses its own workflow definition, which may still have automatic
triggers or may not have the `create_draft` input. Merge this workflow before
creating tags intended for manual draft releases.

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

The signed APK is also checked with `aapt2`, `apksigner`, `zipalign` and `unzip`
on the signing runner:

- application ID: `io.github.bhodrolok.twofactorauthenticator` (the `standard`
  flavor; the Kotlin package namespace stays unchanged)
- `versionName` and `versionCode`: match the validated tag and Gradle
  configuration
- `minSdk`: explicitly required to equal Android 12 / API 31
  (`minSdkVersion:'31'` in `aapt2 dump badging`), not merely match the Gradle
  file, so release metadata cannot claim API 31 for a different APK
- native libraries: `lib/arm64-v8a/libappcore.so` only (`arm64-v8a`)

## Stable release assets and metadata

Every tag release uses these exact asset names:

- `2fa-app-v<versionName>-arm64-v8a.apk`
- `2fa-app-v<versionName>-arm64-v8a.apk.sha256`

The checksum file is `sha256sum` format: `<64-hex>  <apk filename>` (two spaces
before the filename). The draft release body contains:

- short changelog from GitHub's automatic release notes (`--generate-notes`)
- minimum Android: Android 12 (API 31)
- supported ABI: `arm64-v8a`
- full commit SHA
- signing certificate SHA-256 fingerprint

These names and metadata are the contract consumed by the OTA updater. Beta
versions (`-beta.N`) are created as prereleases; drafts are never auto-published.

## One-time keystore setup

Create the release keystore **once** and keep it outside the repository. The
same signing key must be used for every release so existing installations can be
upgraded. Losing the key means existing users cannot upgrade in place and must
uninstall and reinstall a build signed with the new key.

Example with `keytool`:

```sh
keytool -genkeypair -v \
  -keystore ~/keys/2fa-release.keystore \
  -storetype PKCS12 \
  -alias release \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

Choose strong passwords and record them in a password manager. Do not commit
the keystore, its base64 encoding, passwords, or any `keystore.properties` file.
The repository `.gitignore` ignores common keystore/key patterns as a safety
net, but keeping the file outside the working tree is required.

### Back up the keystore

Keep at least two offline, encrypted backups of the keystore and its passwords
in separate locations, and note the key alias and certificate fingerprint.
Access should be limited to release maintainers. Avoid rotating the key unless
it is lost or compromised; a rotation is a breaking change for installed apps.

### Configure the protected `release` environment

Create a GitHub environment named **`release`** in repository settings:

1. Add **required reviewers** (at least the repository owner) so every release
   and rehearsal needs approval before secrets are released to the job.
2. Restrict deployment branches and tags to `main` and the tag pattern `v*` so
   manual rehearsals can run from `main` and manual draft runs can run from `v*`
   tags.
3. Add these **environment secrets** (not repository secrets):
   - `ANDROID_KEYSTORE_BASE64` — base64-encoded keystore file
   - `ANDROID_KEYSTORE_PASSWORD`
   - `ANDROID_KEY_ALIAS`
   - `ANDROID_KEY_PASSWORD`
4. Add this **environment variable** (not a secret):
   - `RELEASE_CERT_SHA256` — expected signing certificate SHA-256 fingerprint,
     colon-separated or bare hex (64 hex characters after removing colons)

Encode the keystore for `ANDROID_KEYSTORE_BASE64` (single line recommended):

```sh
base64 -w0 ~/keys/2fa-release.keystore
```

On macOS use:

```sh
base64 -i ~/keys/2fa-release.keystore | tr -d '\n'
```

Get the expected certificate fingerprint from the keystore:

```sh
keytool -list -v -keystore ~/keys/2fa-release.keystore -alias release \
  | sed -n 's/^[[:space:]]*SHA256: //p' | head -n1
```

The workflow normalizes uppercase/lowercase and optional colons, then requires
the signed APK's signer certificate (from `apksigner verify --print-certs`) to
match `RELEASE_CERT_SHA256`. A mismatch fails the job. The workflow declares
`environment: release` only on the signing job and has no automatic triggers,
so these secrets are never exposed to pull requests or to the build runner that
executes repository scripts. Keep all four signing values only in the `release`
environment.

### Tag ruleset and review recommendation

In addition to the required reviewers on the `release` environment:

- Create a repository ruleset targeting tags matching `v*` that restricts tag
  creation, updates and deletions to release maintainers, and blocks force
  updates/deletion of release tags.
- Only tag commits that have passed CI and been merged to `main`.
- Keep the `release` environment's required reviewers enabled so the signing
  job cannot receive secrets without an explicit approval.

## Manual rehearsal

The default rehearsal runs from `main` and never creates a release or draft.

1. Go to **Actions -> Release -> Run workflow**.
2. In **Use workflow from**, select the `main` branch.
3. Leave **create_draft** unchecked (`false`). Optionally enter the expected
   `version` to assert that it matches `versionName` in
   `android/app/build.gradle.kts`.
4. Choose **Run workflow**, then approve the `release` environment deployment if
   prompted.
5. Wait for the build and sign jobs to finish. The build job validates the
   version and builds the unsigned APK; the fresh signing runner downloads it,
   signs and verifies the APK, checks the fingerprint/API 31/ABI, generates the
   `.sha256` file, and uploads the signed assets as artifact
   `2fa-app-signed-v<versionName>-arm64-v8a`.
6. Download and test the artifact on an Android 12 device, for example:

   ```sh
   unzip 2fa-app-signed-v<versionName>-arm64-v8a.zip
   sha256sum -c 2fa-app-v<versionName>-arm64-v8a.apk.sha256
   adb install -r 2fa-app-v<versionName>-arm64-v8a.apk
   ```

A rehearsal run never creates a draft or published GitHub Release and the
release job is skipped, so no rehearsal job receives `contents: write`. The
signed artifact is retained for 1 day to stay within GitHub Free storage
allowances. On a public repository, workflow artifacts (including this
production-signed rehearsal APK) are downloadable by users with repository read
access during that retention window; the rehearsal summary in the run also
states this.

### Safe commands

These commands only queue a manual workflow or inspect its outputs; none of
them publishes a release.

```sh
# Default rehearsal from main (create_draft defaults to false)
gh workflow run release.yml --ref main

# Rehearsal that asserts the expected version
gh workflow run release.yml --ref main -f version=1.2.3

# Validate an existing tag, then explicitly create a draft from that tag
scripts/validate_release_tag.sh v1.2.3
gh workflow run release.yml --ref v1.2.3 -f create_draft=true

# Download and verify the signed artifact from a completed run (no publishing)
gh run download <run-id> -n 2fa-app-signed-v1.2.3-arm64-v8a
sha256sum -c 2fa-app-v1.2.3-arm64-v8a.apk.sha256
```

Always pass an explicit `--ref` to `gh workflow run`. Do not pass
`create_draft=true` with `main` or any other branch: the workflow rejects it
before building. Passing `create_draft=true` with a `v*` tag only creates a
draft; publishing remains a separate manual action.

## Creating a tag release draft

1. Update `versionName` and `versionCode` together in
   `android/app/build.gradle.kts` using the documented versioning formula, and
   run `scripts/validate_release_tag.sh v<versionName>` before merging. Run the
   CI workflow manually on the candidate branch before merging and on `main`
   before tagging; CI has no automatic pull-request or push triggers.
2. Optionally run a manual rehearsal from `main` and test the artifact.
3. Create and push an annotated tag matching `versionName` from the reviewed
   `main` commit. Pushing the tag does not start any workflow:

   ```sh
   git tag -a v1.2.3 -m "2fa-app v1.2.3"
   git push personal-origin v1.2.3
   ```

4. Run the release workflow manually on that existing tag with `create_draft`
   explicitly enabled:
   - **Actions -> Release -> Run workflow**
   - In **Use workflow from**, select the existing tag `v<versionName>`.
   - Check **create_draft** (`true`).
   - Choose **Run workflow**.
   - Or with the GitHub CLI:

     ```sh
     scripts/validate_release_tag.sh v1.2.3
     gh workflow run release.yml --ref v1.2.3 -f create_draft=true
     ```

   Approve the `release` environment deployment if required; only the signing
   job runs in that environment.
5. The workflow fails on any non-tag ref with `create_draft=true`, tag/version
   mismatch, missing configuration, `apksigner` failure, certificate fingerprint
   mismatch, unexpected application ID/version/SDK/ABI, or checksum error. The
   release job also explicitly lists repository releases (including drafts)
   through the GitHub API and refuses to continue if any release or draft
   already uses the tag. On success it creates a **draft** release titled
   `v<versionName>` with the APK, `.sha256` file, metadata block and
   auto-generated changelog.
6. Review and test the draft before publishing:
   - confirm asset names and metadata in the draft body
   - download both assets and verify `sha256sum -c 2fa-app-v<versionName>-arm64-v8a.apk.sha256`
   - verify the signature locally with the Android build-tools version from
     `android/gradle/libs.versions.toml`:

     ```sh
     apksigner verify --verbose --print-certs 2fa-app-v<versionName>-arm64-v8a.apk
     ```

     The signer SHA-256 digest must match the release body and
     `RELEASE_CERT_SHA256`.
   - install the APK on an Android 12 device (fresh install and upgrade over
     the previous release signed with the same key) and exercise the app.
7. Publish the draft manually in the GitHub Releases UI (or with
   `gh release edit v<versionName> --draft=false`) only after device testing
   succeeds. The workflow never publishes a release. For beta versions the
   draft is marked as a prerelease; it still stays a draft until published.

### Re-runs and failures

- Re-running a failed release workflow rebuilds and re-verifies the APK. For a
  draft run (`create_draft=true` on the tag), the release job checks the
  repository releases API before creating anything and fails if a release or
  draft already exists for the tag (this does not rely on `--verify-tag`).
  Delete any existing draft/release before re-running after a partial release
  failure; the workflow never overwrites one.
- The sign job runs on a fresh runner without checking out or executing
  repository scripts, Gradle or Cargo, so build-time repository code never shares
  a runner with the signing secrets. The release job never receives signing
  secrets.
- Never force-move or re-push a tag for an already published release. Fix the
  version in a new commit and tag a new version instead.
- If the workflow fails on certificate mismatch, check the keystore backup,
  alias, base64 encoding and `RELEASE_CERT_SHA256`. Do not bypass the check.
- Temporary decoded keystore and APK files are created only in `$RUNNER_TEMP` on
  the signing runner, with restrictive permissions for the keystore, and are
  removed by an `always()` cleanup step.

## Linting and local checks

Before creating a tag or dispatching the release workflow, run the normal CI
checks locally and/or trigger the manual CI workflow on `main`:

```sh
cargo test --locked --manifest-path appcore/Cargo.toml
./build_appcore.sh
./build_android.sh standard apk
gh workflow run ci.yml --ref main
```

The release workflow repeats the build and signed verification on clean hosted
runners. It does not run Rust unit tests; rely on manually dispatched CI on
`main` before tagging.

## GitHub Free limits and security notes

- Runs only on standard `ubuntu-24.04` GitHub-hosted runners. No larger runners,
  paid services, or external build/signing services are used.
- The build job has a 45-minute timeout and the signing/release jobs have
  shorter timeouts. Runs are not cancelled (`cancel-in-progress: false`) so a
  manual release or rehearsal run is not interrupted; runs for the same ref are
  serialized.
- Dependency caches use the same keys and paths as CI (`~/.cargo/registry`,
  `~/.cargo/git`, `~/.gradle/caches`, `~/.gradle/wrapper`, `~/.gradle/jdks`) and
  do not cache build output.
- Workflow artifacts are uploaded with `retention-days: 1`:
  - build job: `2fa-app-unsigned-v<versionName>-arm64-v8a`
  - sign job: `2fa-app-signed-v<versionName>-arm64-v8a` (also the rehearsal
    artifact)
  The release job downloads the signed artifact and attaches only the two final
  assets to the draft release. Transient artifacts expire after 1 day; on a
  public repository they are downloadable by users with repository read access
  during retention, including production-signed rehearsal APKs.
- Third-party actions are pinned to immutable commit SHAs, matching the versions
  used by CI where applicable:
  - `actions/checkout` v7.0.1
  - `actions/setup-java` v6.3.0
  - `android-actions/setup-android` v4.0.4
  - `actions/cache` v6.1.0
  - `actions/upload-artifact` v7.0.2
  - `actions/download-artifact` v7.0.0
- The workflow token is read-only by default (`permissions: contents: read`).
  The build and sign jobs explicitly request `contents: read`; only the `release`
  job requests `contents: write`, and it runs only for manual `workflow_dispatch`
  runs on a validated `v*` tag with `create_draft=true` to create the draft
  release. Rehearsals and runs with the default `create_draft=false` skip that
  job entirely. Checkout disables persisted credentials and is used only by the
  build job.
- Fresh-runner separation: the build runner executes repository code and
  toolchains but has no signing secrets or `environment: release`. The signing
  job runs on a fresh runner in the protected `release` environment, performs no
  checkout and runs no repository build scripts/Gradle/Cargo. Signing values are
  referenced only in the signing job's check/decode/sign steps. The release job
  has no signing secrets and only downloads verified assets and creates the
  draft.
- Actual cache and artifact sizes should be checked after the first hosted run
  against the GitHub Free allowances, as with CI.
