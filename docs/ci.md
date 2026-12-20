# Continuous Integration

`.github/workflows/ci.yml` verifies Rust and Android changes on GitHub Actions.
It is manual only: there are no pull request, branch push, or tag push triggers.

## Triggering CI

Start a run from the GitHub Actions UI:

1. Open **Actions -> CI**.
2. Choose **Run workflow**.
3. Select the ref to verify in the **Use workflow from** list (use `main` for
   the default branch).
4. Confirm **Run workflow**.

Or use the GitHub CLI with an explicit ref:

```sh
gh workflow run ci.yml --ref main
```

Opening or updating a pull request and pushing commits or tags does not start
CI. Always pass an explicit `--ref` with `gh workflow run` so it is clear which
commit is being verified.

## Concurrency

Superseded runs for the same ref are cancelled automatically
(`cancel-in-progress: true`). There is no change-detection filter: every manual
run executes the full build and test job against the selected ref, including
documentation-only changes.

## Toolchain

CI uses the same versions as the local build scripts and version catalogs:

| Tool | Version | Source |
| --- | --- | --- |
| Java | 25 (Temurin) | `android/gradle/libs.versions.toml` (`java`) |
| Rust | 1.100.0 | `android/gradle/libs.versions.toml` (`rustc`) |
| Android build tools | 37.0.0 | `android/gradle/libs.versions.toml` (`sdk`) |
| Android compile SDK | 37.2 | `android/app/build.gradle.kts` (`compileSdk`) |
| Android NDK | 30.0.16248370 | `android/gradle/libs.versions.toml` (`ndk`) |
| Rust target | `aarch64-linux-android` | `build_appcore.sh` |

Dependencies are locked by `appcore/Cargo.lock`; the build scripts parse the
catalog and Gradle files directly, so local and CI builds stay aligned.

## What the build job does

1. Runs `cargo test --locked --manifest-path appcore/Cargo.toml`.
2. Runs `./build_appcore.sh` to build the release `libappcore.so` for
   `aarch64-linux-android`.
3. Runs the Android `standard` debug unit tests
   (`:app:testStandardDebugUnitTest`) with the Gradle wrapper and the same
   `java -jar` flags used by `build_android.sh`:
   `java -jar android/gradle/wrapper/gradle-wrapper.jar -q -p android :app:testStandardDebugUnitTest --no-build-cache --no-configuration-cache --no-daemon`.
   The OTA tests use the existing JUnit 4 and `kotlinx-serialization-json`
   dependencies; no extra test dependencies are required.
4. Runs `./build_android.sh standard apk` to build and zipalign the unsigned
   `standard` release APK.
5. Validates the aligned APK: `minSdk` and `targetSdk` match
   `android/app/build.gradle.kts` (currently 31 and 37), only the `arm64-v8a`
   ABI is packaged, `lib/arm64-v8a/libappcore.so` is an AArch64 shared object,
   and the archive is zipaligned.
6. Uploads the aligned APK and `libappcore.so` as a temporary workflow artifact
   retained for 1 day.

No signing keys or repository secrets are required. The workflow requests only
`contents: read`. Release signing is a separate manual workflow documented in
[RELEASING.md](RELEASING.md): its build job runs the same checks on the selected
tag before the isolated signing job, which still takes a single approval of the
protected `release` environment. The manual CI workflow remains independent of
release runs; a tagged release dispatch runs these checks itself, so a separate
CI run or rehearsal is not required.

## Caching and GitHub Free limits

- Runs only on standard GitHub-hosted `ubuntu-24.04` runners. No larger runners,
  paid services, or external build services are used.
- Under GitHub Free, standard GitHub-hosted runner usage is free for public
  repositories. The build job has a 45-minute timeout and superseded manual runs
  for the same ref are cancelled.
- GitHub Free includes 10 GB of Actions cache per repository and 500 MB of
  artifact storage. Cache entries unused for 7 days are evicted, and older
  entries are evicted when the cache limit is exceeded.
- Caches are limited to dependency directories: `~/.cargo/registry`,
  `~/.cargo/git`, `~/.gradle/caches`, `~/.gradle/wrapper`, and `~/.gradle/jdks`.
  Build output directories are not cached. Cache keys follow the Cargo lockfile
  and Gradle configuration.
- One artifact (unsigned APK plus native library) is uploaded per run with
  `retention-days: 1`.
- Actual cache and artifact sizes have not been measured yet and should be
  checked after the first successful hosted run against the GitHub Free
  allowances above.

## Local equivalent

```sh
cargo test --locked --manifest-path appcore/Cargo.toml
./build_appcore.sh
java -jar android/gradle/wrapper/gradle-wrapper.jar -q -p android \
  :app:testStandardDebugUnitTest --no-build-cache --no-configuration-cache --no-daemon
./build_android.sh standard apk
```

The Android build requires `ANDROID_HOME` with the SDK, build tools, and NDK
versions listed above, plus Java 25 on `PATH`. Running these commands locally
does not trigger GitHub Actions.
