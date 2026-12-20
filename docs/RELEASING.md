# Releasing 2fa-app

`.github/workflows/release.yml` is manual only (`workflow_dispatch`; there are
no tag push, branch push, or pull request triggers). A single tagged release
dispatch runs the same checks as CI, builds the standard ARM64 APK once,
validates it before signing, signs and verifies it once in the protected
`release` environment, and then creates a **draft** GitHub Release. An optional
no-draft rehearsal can run from `main`; when explicitly requested with
`create_draft=true` on an existing validated `v*` tag, it creates the draft.
A tagged release does not require a separate CI run or rehearsal. The workflow
never publishes a release. Publication is always a separate manual step after
the draft has been tested on an Android 12 device.

The workflow is split into three jobs on separate fresh hosted runners:

1. **`build`** (`contents: read`, no signing secrets): validates the selected
   ref/tag and version, installs the toolchains, and runs the CI-equivalent
   checks:
   - locked Rust unit tests (`cargo test --locked --manifest-path appcore/Cargo.toml`)
   - native `libappcore.so` build (`./build_appcore.sh`)
   - Android `standard` debug unit tests (`:app:testStandardDebugUnitTest`)
   - ARM64 unsigned aligned APK build once (`./build_android.sh standard apk`)
   - unsigned APK validation before any signing: application ID, version,
     SDK levels, ABI, AArch64 `libappcore.so`, and zipalign
   It uploads the validated unsigned APK as a 1-day artifact. This job never
   receives signing secrets.
2. **`sign`** (`needs: build`, `environment: release`, `contents: read`): a fresh
   runner with no checkout and no repository build scripts, Gradle or Cargo. It
   downloads the unsigned artifact, checks signing configuration, decodes the
   keystore from the protected environment secrets, signs once, verifies the
   signed APK and certificate fingerprint, generates the SHA256 assets and
   uploads the signed assets artifact (`retention-days: 1`). This is the only
   job with `environment: release` and signing secrets, so a run needs one
   approval for signing. For rehearsals this signed artifact is the rehearsal
   artifact; when `create_draft` is true it is the input for the draft release.
   It never creates or publishes a release.
3. **`release`** (`needs: [build, sign]`, manual `workflow_dispatch` on a
   validated `v*` tag with `create_draft=true` only, `contents: write`, no
   signing secrets): downloads the signed assets artifact, explicitly checks
   that no release or draft already exists for the tag, then creates the draft
   GitHub Release. It has no protected environment, so it needs no second
   approval, and it never publishes the release.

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
| `main` branch | `false` (default) | Rehearsal: runs `build` (all CI-equivalent checks), then `sign`, uploads the signed artifact, skips `release`. |
| `main` branch | `true` | Rejected: `create_draft=true` requires a `v*` tag. |
| Any other branch | `false` | Rejected: rehearsals must run from `main`. |
| Any other branch | `true` | Rejected: `create_draft=true` requires a `v*` tag, and rehearsals must run from `main`. |
| Existing `v*` tag matching the Gradle version | `false` | Rehearsal on that tag: runs `build` (all CI-equivalent checks), then `sign`, skips `release`. |
| Existing `v*` tag matching the Gradle version | `true` | Single tagged release dispatch: runs `build` (all CI-equivalent checks), then `sign` after one protected approval, then `release`, which creates a draft GitHub Release. |
| Other tag or mismatched tag | any value | Rejected by tag and version validation (`scripts/validate_release_tag.sh`). |

The workflow checks `github.ref_type` and `github.ref_name`, rejects non-tag
refs when `create_draft=true`, and runs `scripts/validate_release_tag.sh` before
any build or signing step. The workflow itself never creates a Git tag; create
the tag first and then select that existing tag for a manual run. It also never
publishes a release.

A tagged release needs only one explicit manual dispatch and one approval of the
protected `release` environment for the `sign` job. No separate CI run or
rehearsal is required: `build` runs the Rust and Android tests plus the unsigned
APK validations before `sign` can start. Independent manual CI and the no-draft
rehearsal remain available when you want them.

GitHub Actions runs the workflow file at the selected ref. A tag must therefore
point to a commit that already contains this manual-only workflow and the
version bump. An older tag or commit uses its own workflow definition, which may
still have automatic triggers or may not have the `create_draft` input. The
existing `v1.2.5` tag predates this single-approval workflow, so use `v1.2.6`
or later for it. Merge this workflow before creating tags intended for manual
draft releases.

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
scripts/validate_release_tag.sh v1.2.6
```

In CI, the tag can be supplied through `GITHUB_REF_NAME` instead:

```sh
GITHUB_REF_NAME="$GITHUB_REF_NAME" scripts/validate_release_tag.sh
```

The script reads `versionName` and `versionCode` from `android/app/build.gradle.kts`, checks the semantic version format and versionCode encoding, and fails unless the tag is exactly `v<versionName>`. Each value must be a single literal assignment on its own line (an optional trailing `//` comment is allowed); computed or concatenated expressions, duplicate assignments, leading zeros, and oversized numeric components are rejected. The release workflow runs this check before building, and the build job validates the unsigned APK before the signing job can receive it.

Run the validator regression tests with:

```sh
scripts/test_validate_release_tag.sh
```

The build job validates the unsigned APK with `aapt2`, `unzip`, `file` and
`zipalign` before signing:

- application ID: `io.github.bhodrolok.twofactorauthenticator` (the `standard`
  flavor; the Kotlin package namespace stays unchanged)
- `versionName` and `versionCode`: match the validated tag and Gradle
  configuration
- `minSdk`: explicitly required to equal Android 12 / API 31
  (`minSdkVersion:'31'` in `aapt2 dump badging`), not merely match the Gradle
  file, so release metadata cannot claim API 31 for a different APK
- `targetSdk`: matches `android/app/build.gradle.kts`
- native libraries: `lib/arm64-v8a/libappcore.so` only (`arm64-v8a`), and the
  extracted library is an AArch64 shared object
- the APK is zipaligned

The isolated signing job re-checks the signed APK with `aapt2`, `apksigner`,
`zipalign` and `unzip` after signing, including the signer certificate
fingerprint and the application ID, version, minSdk and ABI above.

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
   and rehearsal needs one approval before secrets are released to the `sign`
   job. Only `sign` uses this environment, so the checks in `build` and the
   draft creation in `release` do not add approvals.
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
executes repository scripts. One approval on that environment covers the single
signing job. Keep all four signing values only in the `release` environment.

### Tag ruleset and review recommendation

In addition to the required reviewers on the `release` environment:

- Create a repository ruleset targeting tags matching `v*` that restricts tag
  creation, updates and deletions to release maintainers, and blocks force
  updates/deletion of release tags.
- Only tag reviewed commits that have been merged to `main`; the tagged release
  build job runs the required checks before signing, so a separate CI run is
  optional.
- Keep the `release` environment's required reviewers enabled so the signing
  job cannot receive secrets without an explicit approval.

## Manual rehearsal

This rehearsal is optional: a tagged release dispatch runs the same checks and
signing flow itself, so no separate rehearsal is required. The rehearsal runs
from `main` and never creates a release or draft. It still runs the full
CI-equivalent build checks and requires the one protected approval for signing.

1. Go to **Actions -> Release -> Run workflow**.
2. In **Use workflow from**, select the `main` branch.
3. Leave **create_draft** unchecked (`false`). Optionally enter the expected
   `version` to assert that it matches `versionName` in
   `android/app/build.gradle.kts`.
4. Choose **Run workflow**. The build job runs without an approval prompt; when
   the signing job starts, approve the `release` environment deployment once.
5. Wait for the build and sign jobs to finish. The build job validates the
   version, runs the locked Rust tests and Android unit tests, builds the native
   library and unsigned APK once, and validates the unsigned APK. The fresh
   signing runner downloads it, signs and verifies the APK, checks the
   fingerprint/API 31/ABI, generates the `.sha256` file, and uploads the signed
   assets as artifact `2fa-app-signed-v<versionName>-arm64-v8a`.
6. Download and test the artifact on an Android 12 device, for example:

   ```sh
   gh run download <run-id> -n 2fa-app-signed-v<versionName>-arm64-v8a -D signed-apk
   (cd signed-apk && sha256sum -c 2fa-app-v<versionName>-arm64-v8a.apk.sha256)
   adb install -r signed-apk/2fa-app-v<versionName>-arm64-v8a.apk
   ```

A rehearsal run never creates a draft or published GitHub Release and the
release job is skipped, so no rehearsal job receives `contents: write`. The
signed artifact is retained for 1 day to stay within GitHub Free storage
allowances. On a public repository, workflow artifacts (including this
production-signed rehearsal APK) are downloadable by users with repository read
access during that retention window; the rehearsal summary in the run also
states this.

### Rehearsal commands

These commands queue an optional manual rehearsal or inspect its output; none
of them publishes a release or enables draft creation.

```sh
# Optional rehearsal from main
gh workflow run release.yml --ref main

# Optional rehearsal that asserts the expected version
gh workflow run release.yml --ref main -f version=1.2.6

# Download and verify the signed artifact from a completed rehearsal
gh run download <run-id> -n 2fa-app-signed-v1.2.6-arm64-v8a -D signed-apk
(cd signed-apk && sha256sum -c 2fa-app-v1.2.6-arm64-v8a.apk.sha256)
```

Always pass an explicit `--ref` to `gh workflow run` so it is clear which
commit is being verified.

## Creating a tag release draft

1. **Bump Gradle first.** Update `versionName` and `versionCode` together in
   `android/app/build.gradle.kts` using the documented versioning formula before
   creating the tag, and run `scripts/validate_release_tag.sh v<versionName>`
   before merging. Do not create the release tag until that version bump is
   merged to `main`. Running separate manual CI is optional; the tagged release
   build job runs the same checks before signing.
2. Optionally run a manual rehearsal from `main` and test the artifact.
3. Create and push an annotated tag matching `versionName` from the reviewed
   `main` commit that contains the Gradle bump. Pushing the tag does not start
   any workflow:

   ```sh
   git tag -a v1.2.6 -m "2fa-app v1.2.6"
   git push personal-origin v1.2.6
   ```

4. Run the release workflow once manually on that existing tag with
   `create_draft` explicitly enabled:
   - **Actions -> Release -> Run workflow**
   - In **Use workflow from**, select the existing tag `v<versionName>`.
   - Check **create_draft** (`true`).
   - Choose **Run workflow**.
   - Or with the GitHub CLI:

     ```sh
     scripts/validate_release_tag.sh v1.2.6
     gh workflow run release.yml --ref v1.2.6 -f version=1.2.6 -f create_draft=true
     ```

   The build job runs the CI-equivalent checks without an approval prompt. When
   the signing job starts, approve the protected `release` environment once;
   only the signing job runs in that environment.
5. The workflow fails on any non-tag ref with `create_draft=true`, tag/version
   mismatch, failed Rust or Android tests, failed unsigned APK validation,
   missing configuration, `apksigner` failure, certificate fingerprint mismatch,
   unexpected application ID/version/SDK/ABI, or checksum error. The release
   job also explicitly lists repository releases (including drafts) through the
   GitHub API and refuses to continue if any release or draft already uses the
   tag. On success it creates a **draft** release titled `v<versionName>` with
   the APK, `.sha256` file, metadata block and auto-generated changelog.
6. Review and test the draft before publishing:
   - confirm asset names and metadata in the draft body
   - download both assets into a directory and verify from that directory
     `sha256sum -c 2fa-app-v<versionName>-arm64-v8a.apk.sha256`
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

### Single-approval release commands

One dispatch on the validated tag runs the equivalent CI checks, waits for one
approval of the protected `release` environment for the signing job, and then
creates the draft without another approval. None of these commands publishes a
release.

```sh
scripts/validate_release_tag.sh v1.2.6
gh workflow run release.yml --ref v1.2.6 -f version=1.2.6 -f create_draft=true
gh run list --workflow release.yml --limit 1
gh run watch <run-id>
gh run view <run-id> --web

# Download and verify the signed artifact (no publishing)
gh run download <run-id> -n 2fa-app-signed-v1.2.6-arm64-v8a -D signed-apk
(cd signed-apk && sha256sum -c 2fa-app-v1.2.6-arm64-v8a.apk.sha256)
```

Open the run in the browser with `gh run view <run-id> --web` and approve the
`release` environment once when prompted; the draft release job starts
automatically after signing and needs no second approval. Always pass an
explicit `--ref` to `gh workflow run`. Do not pass `create_draft=true` with
`main` or any other branch: the workflow rejects it before building. Passing
`create_draft=true` with a `v*` tag only creates a draft; publishing remains a
separate manual action. Use `v1.2.6` or later: the `v1.2.5` tag predates this
single-approval workflow.

### Re-runs and failures

- **Re-run all jobs** reruns the tests, rebuilds and validates the unsigned
  APK, requires one approval for the signing job, re-verifies the signed APK,
  and attempts draft creation again. Use this when you need fresh checks or
  artifacts, or when anything about the run has changed.
- **Re-run failed jobs** only reruns failed jobs and their dependents; already
  completed jobs may be reused. If signing already completed, its signed
  artifact may be reused without another approval prompt while artifacts are
  retained, so a failed draft release can be retried from that same signed
  artifact. If build or signing failed, those jobs rerun and signing requires
  one approval again.
- For a draft run (`create_draft=true` on the tag), the release job checks the
  repository releases API before creating anything and fails if a release or
  draft already exists for the tag (this does not rely on `--verify-tag`). The
  workflow never overwrites one. If an incomplete draft from a failed attempt
  exists, review it first; delete only that incomplete draft if needed before
  retrying. Never delete a published release for a retry; leave it intact and
  use a new version and tag for any new attempt.
- The sign job runs on a fresh runner without checking out or executing
  repository scripts, Gradle or Cargo, so build-time repository code never shares
  a runner with the signing secrets. The release job never receives signing
  secrets and needs no environment approval.
- Never force-move or re-push a tag for an already published release. Fix the
  version in a new commit and tag a new version instead.
- If the workflow fails on certificate mismatch, check the keystore backup,
  alias, base64 encoding and `RELEASE_CERT_SHA256`. Do not bypass the check.
- Temporary decoded keystore and APK files are created only in `$RUNNER_TEMP` on
  the signing runner, with restrictive permissions for the keystore, and are
  removed by an `always()` cleanup step.

## Local checks and optional manual CI

The tagged release build job runs the full CI-equivalent checks before signing,
so neither a separate CI workflow run nor a rehearsal is required. For local
verification, run:

```sh
cargo test --locked --manifest-path appcore/Cargo.toml
./build_appcore.sh
java -jar android/gradle/wrapper/gradle-wrapper.jar -q -p android \
  :app:testStandardDebugUnitTest --no-build-cache --no-configuration-cache --no-daemon
./build_android.sh standard apk
```

The independent manual CI workflow is still available on a candidate branch or
`main` when you want a hosted check before creating a tag:

```sh
gh workflow run ci.yml --ref main
```

The release workflow runs the same locked Rust tests, Android unit tests,
native library build, unsigned ARM64 APK build and pre-sign APK validations on
clean hosted runners, followed by isolated signing and post-sign verification.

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
  toolchains, including the CI-equivalent tests and unsigned APK validation, but
  has no signing secrets or `environment: release`. The signing job runs on a
  fresh runner in the protected `release` environment, performs no checkout and
  runs no repository build scripts/Gradle/Cargo. Signing values are referenced
  only in the signing job's check/decode/sign steps. The release job has no
  signing secrets, no protected environment, and only downloads verified assets
  and creates the draft.
- Actual cache and artifact sizes should be checked after the first hosted run
  against the GitHub Free allowances, as with CI.
