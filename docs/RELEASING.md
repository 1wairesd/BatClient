# Releasing BatClient

GitHub Releases is the source of official publications. This phase only prepares
release files and publication automation; it does not implement BatMineWeb,
mirroring, downloads, telemetry, Modrinth, or Discord announcements.

## Tools and trust boundaries

The two Gradle projects remain independent. Minecraft 1.21.11 uses Java 21;
Minecraft 26.3 uses Java 25. Release scripts require Python 3.11+ and use
only its standard library. CI selects Python 3.12. No pip packages are required.

`scripts/release-metadata.gradle` exports direct, explicitly versioned Gradle build
inputs beside each final distribution JAR. `scripts/release.py` independently
reads the final ZIP/JAR, without extracting or executing it. It checks identity,
requirements, bytecode headers, license notices, sizes, CRCs, and SHA-256.

These are different kinds of evidence:

- JAR metadata establishes the requirements declared by the distributed mod.
- Gradle metadata records the direct dependency versions used to build it.
- A successful build is not an in-game compatibility test. This pipeline does
  not run Minecraft and therefore emits an empty `testedDependencyVersions`.

SHA-256 establishes byte integrity, not the safety of the code or the absence
of a compromised repository, maintainer account, action, or build dependency.

## Versioning

The only product version source is root `version.properties`.

- Stable: `1.0.0`, `1.1.0`, `2.0.0`.
- Prerelease: `1.1.0-alpha.1`, `1.1.0-beta.1`, `1.1.0-rc.1`.
- The Git tag must be exactly `v` followed by that version.
- Core numbers and numeric prerelease identifiers cannot have leading zeroes.
- SemVer build metadata (`+build`) is intentionally excluded from release
  versions: `+mc...` is reserved for the distribution filename convention.

The version must match the tag, every JAR's `fabric.mod.json`, filenames, build
metadata, and manifest. Each distribution JAR declares one exact Minecraft
version; a broad metadata range is not evidence that untested versions work.

Prereleases always publish with `prerelease=true` and `make_latest=false`.
A stable release becomes latest only when no higher published stable SemVer
exists. An unrecognized published version conservatively prevents promotion.
Publishing an older maintenance release therefore does not displace a newer one.

## Manifest v1

Every release contains two distribution JARs and `manifest.json`:

- `batclient-{version}+mc1.21.11.jar`
- `batclient-{version}+mc26.3.jar`
- `manifest.json`

The formal structural schema is [manifest-v1.schema.json](../schemas/manifest-v1.schema.json).
The dependency-free executable validator is `validate_manifest()` in
`scripts/release.py`; `verify` also checks cross-field and physical-file invariants
that JSON Schema cannot express.

| Field | Meaning |
| --- | --- |
| `schemaVersion` | Integer `1`, the manifest contract version, independent of the product version. |
| `product` | Constant `batclient`. |
| `version` | Product release SemVer, without the Git tag's `v`. |
| `sourceCommit` | Full 40-character lowercase Git commit SHA for the checkout. CI also checks the remote tag. |
| `artifacts` | Distribution artifacts, sorted in the supported-target order. |
| `fileName` | Exact basename `batclient-{version}+mc{minecraft}.jar`; never a local path or URL. |
| `minecraftVersions` | Explicit supported Minecraft versions. v1 currently permits one exact target per JAR. |
| `loader` | Constant `fabric`. |
| `minimumLoaderVersion` | Minimum declared Fabric Loader version. |
| `javaMajor` | Java major declared by metadata and checked against class-file headers and build inputs. |
| `dependencies` | Required mod IDs mapped to Fabric version constraints, currently `{"fabric-api":"*"}`. Java, Minecraft and Loader have dedicated fields. |
| `buildDependencyVersions` | Direct Gradle build versions keyed by mod ID: `fabricloader` and `fabric-api`. These are not minimum-version claims or a full transitive dependency lock. |
| `testedDependencyVersions` | Exact build dependency versions with separate runtime-test evidence. Empty in this pipeline. A nonempty map must be a matching subset of build versions. |
| `size` | Exact final JAR size in bytes. |
| `sha256` | Lowercase 64-character SHA-256 of the final distributed bytes. |

The manifest does not duplicate publication dates, release notes, or the GitHub
prerelease flag. GitHub remains authoritative for those mutable release fields.
No secrets, machine paths, account details, or private repository references are
included. Intermediate Gradle metadata is transferred between CI jobs but is not
published as a Release Asset.

### Schema evolution

Consumers must reject unknown `schemaVersion` values and malformed v1 data rather
than guess compatibility or distribute unverified files. A future mirror should
retain its previous valid catalog when a new release is unsupported.

v1 is closed: unknown fields are rejected, and names, types and semantics do not
change in place. New fields or a different multi-target/dependency representation
require a new schema version. New Minecraft targets, product versions, and hashes
fit the existing schema. Adding a target requires updating the build configuration,
the target/project mapping in `scripts/release.py`, and the two caller workflow
matrices; it does not require changing manifest v1.

## Prepare CHANGELOG

Before a tag is created, add exactly one `## [<version>]` section for that exact
stable or prerelease version. Move only changes actually included in the release
out of `[Unreleased]`. Leave future changes in `[Unreleased]`.

The extractor fails on a missing, duplicate, or empty matching section. It never
falls back to `[Unreleased]`, never truncates at 80 lines, ignores version headings
inside fenced examples, and preserves Markdown and used reference links. Standard
Keep a Changelog link definitions should use one line each.

The existing `[1.0.0]` section is the first-release feature list. Its planned label
does not claim that a public release has already occurred. Do not invent a release
date before publication.

## Local checks and generation

Run from the repository root unless a directory is specified. On Windows use
`gradlew.bat` instead of `./gradlew`, and select the stated JDK with `JAVA_HOME`.

```bash
python -m unittest discover -s scripts -v
python scripts/release.py preflight

# Java 21, working directory: minecraft-1.21
./gradlew clean :mc12111:build :mc12111:writeReleaseMetadata :common:check --no-daemon

# Java 25, working directory: minecraft-26
./gradlew clean build writeReleaseMetadata --no-daemon
```

Use a fresh staging directory. `collect` does not delete or overwrite an existing
directory. Replace the example tag with the exact current product version and
the example commit with `git rev-parse HEAD`:

```bash
python scripts/release.py collect --directory build/local-release
python scripts/release.py generate --directory build/local-release --tag v1.0.0 --commit <full-checkout-commit>
python scripts/release.py verify --directory build/local-release --tag v1.0.0 --commit <full-checkout-commit>
python scripts/release.py notes --tag v1.0.0 --output build/release-notes.md
```

The result is `build/local-release/jars/manifest.json` plus the exact distribution
JARs. The adjacent `info/` directory is required to reverify the build inputs.
`generate` and `verify` require the supplied commit to match the checkout HEAD.
Local checks intentionally permit an untagged/dirty checkout for development;
its manifest is a validation sample, not release provenance. Before a real tag,
commit and review all intended changes and verify a clean checkout.

Archives have normalized timestamps and reproducible file ordering. Exact byte
reproduction still depends on the same toolchains and dependencies, including the
existing Loom snapshot in the 1.21 project. The scripts reject changed binaries
on a rerun rather than assuming a rebuild must be identical.

## CI and release process

`build.yml` runs contract tests and independent Java 21/25 builds via
`build-target.yml`. Each job uploads only its inspected final JAR and Gradle
metadata. Aggregation retains separate artifact directories, checks the exact
two-target set, and rejects collisions instead of silently merging filenames.
CI artifacts expire after seven days and are not official releases.

For a stable release:

1. Prepare the version and matching changelog section.
2. Run local tests, clean builds and manifest verification.
3. Review and commit the intended changes; check that the working tree is clean.
4. With maintainer authorization, push the reviewed commit and its exact `v...`
   tag. These are manual publishing actions, not actions performed by local checks.
5. Observe `Release`: preflight → independent builds → complete contract
   verification → candidate upload → revalidation → draft preparation → remote
   byte verification → publication → post-publication verification.

For a prerelease, use a version such as `1.1.0-rc.1` and its matching changelog
section and tag. All other checks are identical; no independent prerelease toggle
can contradict the SemVer.

All jobs use read-only repository permissions except the final publication job,
which needs `contents: write`. Its publisher step uses `GITHUB_TOKEN` supplied by
GitHub; there are no personal tokens or literal secrets. Checkout does not persist
credentials. Actions are pinned to full commit SHAs with major-version comments.
The publisher fixes the official repository and GitHub.com hosts, bounds responses,
does not forward Authorization to signed asset redirects, and never logs those URLs.

## Interruption, reruns and immutability

| Existing state | Result |
| --- | --- |
| No release | Create a draft for the existing verified tag, upload all three files, read back and verify every file, then publish. |
| Matching partial draft | Verify existing files by size and downloaded SHA-256; upload only missing files; verify the complete set before publication. |
| Complete matching draft | Reverify all remote bytes and publish. |
| Matching published release | Verify the exact remote file set and bytes, then succeed without any mutation. |
| Published release with a missing file | Stop; never repair or alter a published release automatically. |
| Same name, different bytes, or unexpected assets | Stop without replacement or deletion. Publish changed product bytes under a new version. |
| Conflicting draft source, channel or notes | Stop for maintainer inspection; do not adopt an unrelated draft. |
| Upload failure, timeout or lost write response | No automatic write retry. A subsequent workflow rerun first reconciles durable remote state. |
| Incomplete GitHub upload in `starter` state | Stop for manual draft inspection; do not silently delete it. |

The publisher has no asset-delete or asset-replace operation. It verifies the tag
commit before draft creation and again before publication. The workflow serializes
all release runs, including latest-stable selection. GitHub concurrency allows one
running and one pending run; rapid additional tag pushes may replace a pending run,
so inspect cancelled runs and rerun the intended tag explicitly.

Do not edit/publish drafts concurrently by hand. GitHub REST does not offer a
transaction spanning all uploads and manual actors: workflow concurrency only
coordinates this workflow. The draft gate prevents this workflow from intentionally
publishing a partial set, but cannot fence an independently authorized human.
Repository-level immutable releases can additionally prevent later manual changes;
this tooling does not change repository settings. Consumers must still verify hashes.

The real publisher is explicitly gated by `--execute`, GitHub Actions context,
the official repository, and the matching CI tag/commit. Unit tests use only an
in-memory GitHub fixture and never create real releases.
