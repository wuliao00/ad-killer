# Stable release acceptance — 0.7.0 owner override

On 2026-12-17 the project owner reviewed the checklist below and explicitly directed that
**0.7.0** be published as a stable release. Items marked **owner-waived** or
**owner-deferred** are not claims that the corresponding verification was performed. The
known gaps remain disclosed in the [0.7.0 release notes](0.7.0.md), and the owner accepted
those gaps for this release.

This record applies to 0.7.0 only. It removes the unchecked-box gate for this release; it
does not mark waived tests as passed. Re-review the checklist before any later stable
release.

| Requirement | 0.7.0 status | Evidence / decision |
| --- | --- | --- |
| GKD subscription execution scope is complete or explicitly accepted as a stable subset by the project owner. | **Owner-accepted stable subset.** | Incomplete GKD preKeys/scopeKeys, cross-group/global groups, full context, dynamic priority/forced scheduling and multi-step action chains remain. They are disclosed in `docs/releases/0.7.0.md` §未完成与风险; the owner directed the stable release knowing this. |
| Screenshot learning, multilingual UI, network/debug tooling, touch traces and external invocation requirements are implemented and reviewed, or explicitly deferred by the project owner. | **Partially implemented; remainder owner-deferred for 0.7.0.** | Manual bounded screenshot learning, staged multilingual UI and bounded external pause management exist. Automatic L3–L6, CNN/detector recognition, network/Cookie debugging and system touch traces remain unimplemented and are listed in the 0.7.0 release notes; the owner deferred them for this release. |
| Optional Private DNS: actual Shizuku/OEM/permission-revocation checks and recovery/uninstall instructions reviewed; provider-only emulator tests are not daemon acceptance. | **Not verified on device; owner-waived for 0.7.0.** | Recovery/limitations are documented in `docs/PRIVATE_DNS.md`. Emulator settings-provider tests are explicitly not Shizuku/OEM acceptance; the owner waived the missing device checks for this release (disclosed in the 0.7.0 notes). |
| Authorized real-device accessibility and Shizuku execution tests pass, including pause, whitelist, locked screen, stale nodes, reward-ad BACK, and current Bilibili/video behavior. | **Not performed; owner-waived for 0.7.0.** | No real-device acceptance run exists for this release. The 0.7.0 release notes explicitly state that real-device accessibility/Shizuku acceptance is not completed; the owner directed publication anyway. |
| GPL source/attribution and resolved runtime dependency inventory reviewed. | **Reviewed / met.** | `THIRD_PARTY_NOTICES.md`, `LICENSE`, `licenses/`, `selector/NOTICE.md`, `selector/upstream.json`, `docs/OPEN_SOURCE_RESEARCH.md` and selector provenance hashes were reviewed; the matching source archive is attached to the release with `SHA256SUMS.txt`. |
| Existing formal signing key configured in GitHub; signer fingerprint independently confirmed. Upgrade compatibility with previously installed builds documented. | **Met.** | Five `ANDROID_*` Actions Secrets and the `formal-release` environment are configured. Certificate SHA-256: `91040ef1ed610bd6d9c43f5e4a1a2df3b1b7da7c54b175f59648b623e6a1a204` (RSA 2048, V2, one signer), as confirmed in the attached `signature.txt` of the signed prereleases and of this release. Upgrade/downgrade caveats (0.5 Debug-signed builds cannot be updated in place) are documented in `docs/releases/0.7.0.md` §安装与签名. |
| Release notes, versionCode/versionName, tested commit, CI and privacy/security review approved; PR merged only after these reviews pass. | **Completed through this release process.** | `docs/releases/0.7.0.md` is the reviewed release notes; `versionCode = 10`, `versionName = "0.7.0"`. The reviewed change was merged into `main` before `release.yml` was dispatched on `main`; the workflow runs the build, unit/lint, privacy/manifest, GPL and API 26/34/35/36 checks, then signs and verifies the release APK at that tested commit. |
