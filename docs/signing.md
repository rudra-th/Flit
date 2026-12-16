# Signing the Windows installer

The Android APK is signed by Gradle with Flit's own release key and needs no
outside service. The Windows installer is unsigned and ships that way in 1.0.0,
so SmartScreen warns on the first run. SignPath Foundation was considered for
1.0.0 and deferred: nothing was submitted, and the repository does not claim a
code-signing policy.

This file is the maintainer's runbook for revisiting the free option, **SignPath
Foundation**. The pipeline steps are already wired and stay dormant while the
`FLIT_SIGNPATH` repository variable is unset.

## What gets signed, and what does not

| Artifact | Signed by | Notes |
| --- | --- | --- |
| `Flit_<version>_x64-setup.exe` | nothing in 1.0.0 | Unsigned NSIS installer; SignPath Foundation (Authenticode) if signing is enabled later |
| `Flit-<version>-windows-x64.zip` | nothing | Portable build; the README says it is unsigned |
| `Flit-<version>-android.apk` | Flit's release key (apksigner) | Unchanged since 0.5.0 |
| `latest.json` | Flit's updater key (minisign) | A signature over the installer, not a Windows certificate |

When signing is enabled, two different signatures are in play and they are not
interchangeable:

- **Authenticode** is what Windows shows in the SmartScreen and Properties
  dialogs. It answers "who packaged this".
- **The Tauri updater signature** (`.sig`, minisign, keyed by the `pubkey` in
  `tauri.conf.json`) is what an installed Flit checks before it replaces itself.
  It answers "is this the file this project published".

Signing the installer with Authenticode **changes its bytes**, which invalidates
the updater `.sig` that was produced at bundle time. After the installer is
replaced, the updater signature must be regenerated over the signed file, and
`apps/desktop/scripts/verify-update-signature.mjs` must pass. Skipping that is
the one failure that looks green and bricks updates for every installed copy.

## Slugs to create

These names are used by `.github/workflows/ci.yml`; change them in both places
if SignPath asks for different ones.

| Thing | Slug |
| --- | --- |
| Organization | `flit` |
| Project | `flit` |
| Signing policy | `release-signing` |
| Artifact configuration | `flit-nsis-installer` |

## Artifact configuration

The file Tauri produces is:

```
apps/desktop/src-tauri/target/release/bundle/nsis/Flit_<version>_x64-setup.exe
```

The release job later copies it to `Flit-<version>-windows-x64-setup.exe`, but
SignPath signs the bundle output, so the artifact configuration matches the
`Flit_<version>_x64-setup.exe` name.

Read the real version resource out of a built installer before writing the
configuration; do not guess a field:

```powershell
(Get-Item .\apps\desktop\src-tauri\target\release\bundle\nsis\*-setup.exe).VersionInfo |
  Format-List ProductName, ProductVersion, FileVersion, CompanyName, LegalCopyright
```

The configuration is kept in `docs/signing/artifact-configuration.xml` and
uploaded to SignPath once, when the project is created.

## Per-release procedure (when signing is enabled)

1. Push the `v<version>` tag. `package (windows)` builds the installer and
   uploads it as the `flit-unsigned-installer` artifact.
2. The signing step submits it and waits, up to one hour. SignPath requires a
   human to approve each request: approve it in the SignPath UI while the job
   waits.
3. The action downloads the signed artifact. The job replaces the bundle output
   with it and checks `Get-AuthenticodeSignature` reports `Valid` with a
   SignPath Foundation subject.
4. The job regenerates the updater `.sig` over the signed bytes and runs the
   verifier. Only then does the release publish.

A timeout is an unapproved request, not a bad build: approve, then re-run the
job. Do not re-tag.

## Required secrets and variables

| Name | Kind | What it is |
| --- | --- | --- |
| `SIGNPATH_API_TOKEN` | secret | REST API token from the SignPath account |
| `SIGNPATH_ORGANIZATION_ID` | secret | Organization id shown in SignPath |
| `FLIT_SIGNPATH` | variable | `on` enables the signing steps; unset keeps the unsigned path |

With `FLIT_SIGNPATH` unset, the package job behaves exactly as it did for
0.6.0: the Tauri signature covers the unsigned installer, and the release notes
say the installer is unsigned.

## Applying

SignPath Foundation requires the project's home page and repository to publish a
code-signing policy with its exact phrase and roles. Those sections were removed
for 1.0.0 when signing was deferred; restore them before applying. Then apply at
<https://signpath.org/apply> with:

- Project name: Flit
- Repository: <https://github.com/rudra-th/Flit>
- Licence: MIT OR Apache-2.0
- Download page: <https://getflit.surge.sh>
- Existing release: the latest tag
- Build system: GitHub Actions
- Artifact: Windows PE, NSIS installer

MFA must be enabled on both the GitHub and the SignPath account. The policy
names one person as committer, reviewer and approver; if SignPath requires a
second reviewer, a second maintainer has to be added rather than inventing one.

## Status

| Date | Event |
| --- | --- |
| 2026-12-16 | Policy sections written and published for an application. |
| 2026-12-16 | Decision before 1.0.0: skip signing for this release. Policy sections removed from README and the site; no application submitted. |

## When signing is deferred

1.0.0 ships unsigned with the honest copy: the installer is unsigned, SmartScreen
warns once, and the checksum and updater signature still prove the download is
the published file. Revisit signing after 1.0.0. Do not buy a certificate and do
not delay the tag for an external review.
