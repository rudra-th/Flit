# Signing the Windows installer

The Android APK is signed by Gradle with Flit's own release key and needs no
outside service. The Windows installer is the open problem: it ships unsigned
today, so SmartScreen warns on the first run.

This file is the maintainer's runbook for the free option, **SignPath
Foundation**, and the fallback when it is not available. The public promise
lives in `README.md#code-signing-policy` and on the site; this file is the
procedure behind it.

## What gets signed, and what does not

| Artifact | Signed by | Notes |
| --- | --- | --- |
| `Flit_<version>_x64-setup.exe` | SignPath Foundation (Authenticode) | The NSIS installer the release publishes |
| `Flit-<version>-windows-x64.zip` | nothing | Portable build; the README says it is unsigned |
| `Flit-<version>-android.apk` | Flit's release key (apksigner) | Unchanged since 0.5.0 |
| `latest.json` | Flit's updater key (minisign) | A signature over the installer, not a Windows certificate |

Two different signatures are in play and they are not interchangeable:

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

## Per-release procedure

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

Apply at <https://signpath.org/apply> with:

- Project name: Flit
- Repository: <https://github.com/rudra-th/Flit>
- Licence: MIT OR Apache-2.0
- Download page: <https://getflit.surge.sh>
- Policy anchor: <https://getflit.surge.sh/#code-signing-policy>
- Repository policy: <https://github.com/rudra-th/Flit#code-signing-policy>
- Existing release: <https://github.com/rudra-th/Flit/releases/tag/v0.6.0>
- Build system: GitHub Actions
- Artifact: Windows PE, NSIS installer

MFA must be enabled on both the GitHub and the SignPath account. The policy
names one person as committer, reviewer and approver; if SignPath requires a
second reviewer, a second maintainer has to be added rather than inventing one.

## Status

| Date | Event |
| --- | --- |
| 2026-12-16 | Policy sections written and published; application not yet submitted. |

## If the application is rejected, or approval misses the release

Ship 1.0.0 unsigned. Keep the honest copy: the installer is unsigned, SmartScreen
warns once, the checksum and the updater signature still prove the download is
the published file. Revisit signing in 1.0.1. Do not buy a certificate and do
not delay the tag for an external review.
