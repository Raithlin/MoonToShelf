# Continuous integration

`.github/workflows/ci.yml` runs for pull requests targeting `main`, pushes to
`main`, and manual dispatch after the workflow reaches the default branch.

| Check | Coverage |
|---|---|
| Repository checks | Python regressions, source/privacy hygiene, wrapper checksum, CI policy and actionlint |
| Native receiver | Go 1.26.5 tests with race detection and `go vet` |
| Android | JDK 21, core/app JVM tests, Android lint, debug and unsigned release builds for both supported ABIs, then API-36 x86-64 instrumentation |

The Android suite excludes the opt-in `CatalogueLiveProbeTest`: normal CI uses
synthetic data and must not depend on Goodreads, Open Library or a personal
library. Building tools/dependencies and the emulator still requires internet;
'offline instrumentation' describes application tests, not an air-gapped build.
The Android job uploads test/lint reports for seven days, including on failure.
It does not upload APKs, app databases, signing files or device captures.

## Permissions and supply chain

- All third-party actions are pinned to reviewed release commit hashes.
- The workflow token has only `contents: read`; checkout does not persist it.
- No personal tokens, signing credentials or repository secrets are referenced.
- Untrusted PR code does not run under `pull_request_target`.
- Gradle cache writes are limited to `main`; superseded runs are cancelled.
- Repository tests explicitly use the hosted runner's temporary directory.
- Android setup exports the pinned NDK path through `GITHUB_ENV` and checks its
  revision, rather than inheriting the runner image's default NDK selection.
- KVM permissions are configured only on the disposable hosted Ubuntu runner,
  never on a developer's workstation or a connected phone.
- There is no release, package publication, signing or deployment job.

Workflow changes require GitHub's appropriate Workflows write permission when
pushing. Branch protection and required checks are not automatically changed;
use the stable job names above if enabling required checks after a successful run.
A passing GitHub runner build is not an official F-Droid worker build, admission,
reproducibility proof or production-signed release.

## Local checks

Use a virtual environment with `scripts/requirements-ci.txt` installed to run
all Python tests (`python -m unittest discover -s scripts/tests -v`). PyYAML is
used only to inspect the workflow contract, not shipped in the Android app.
Run `python scripts/check-repository-hygiene.py` and
`go run github.com/rhysd/actionlint/cmd/actionlint@v1.7.12` at the repository root.
Native checks run in `native/receiver`: `go test -race ./...` and `go vet ./...`.
Android commands and SDK pins are recorded directly in the workflow and
[Android foundation](ANDROID-FOUNDATION.md).

The CI policy tests were observed failing for the absent workflow, then all
12 Python tests, repository hygiene and actionlint passed locally. Hosted-run
results must be verified separately; configuration validation alone is not green CI.

The first hosted run passed native race tests/vet and exposed an unset `TMPDIR`
in the repository job. Independent review found the NDK-selection issue above.
Both have observed failing CI-policy regressions and configuration fixes; the
policy now also checks active steps, report-path allowlists and cache policy.

The replacement run passed repository/native jobs and Android build/lint/JVM
checks. Its 108-test API-36 instrumentation suite exposed an edition-pagination
test that queried an uncomposed lazy-list button. A 21-work-page fixture reproduced
the failure; list-driven scrolling fixed it, with all eight picker tests passing
locally on API 37. No assertions were removed and no extra tests were excluded.
