# Verification record

## 0.3.0 — private gallery downloads

- URL, number and title routing, same-origin session cookies, redirects, refused/truncated responses, cancellation cleanup, and page integrity are covered by `GalleryDownloadTest`.
- Three tests in `GalleryDownloadInstrumentedTest` passed on a project-owned Android 16 emulator. A generated HTTPS test page offered a real WebView Blob ZIP; multiple acknowledged slices reproduced the original bytes, and the imported private item kept the ordered pages. Locked activity entry and rejection of mismatched gallery metadata were also exercised.
- The website's own signed-in export must be checked on the owner's device. Tests use generated archives and no live-site credentials.

## Earlier releases

## Completed before the final review changes

- Android 16 / API 36 app compilation and debug APK assembly.
- 15 JVM tests passed, including all four local user archive fixtures with 37, 39,
  47, and 65 pages; the mixed archive preserves `35.png`.
- Four instrumented tests passed on the physical Android 16 device: real PDF
  rendering/page-position persistence/bookmark use, EPUB pagination and reopening,
  mixed-format comic ordering/private access, and PIN/background locking.
- Screens reviewed with neutral generated content: PDF, EPUB first/second page,
  and the populated library. EPUB's explicit measured viewport yields the expected
  readable chapter layout (the sample is approximately 29 pages per chapter).
- Debug APK signature verification and 16 KB ZIP alignment verification passed.

## Final review fixes

- Locking invalidates pending PIN and biometric authentication, and successful
  authentication checks/commits the current generation atomically.
- A page jump to the current normalized destination closes the panel without
  creating an animation that can never become ready.
- Cross-chapter EPUB links retain their fragment and resolve it after pagination.
- Regression coverage for all three changes is included in the instrumented tests.

## Final handoff checks

- `:app:assembleRelease`: passed; the APK is signed and non-debuggable.
- `:app:assembleDebugAndroidTest`: passed with the expanded regression tests.
- `:app:testDebugUnitTest`: 17 passed, 0 failed, 0 skipped, including explicit right-turn motion independent of reading direction.
- `:app:lintRelease`: passed with no errors; non-blocking dependency/KTX suggestions remain.
- `apksigner verify --verbose`: passed (APK Signature Scheme v2).
- `zipalign -c -P 16 4`: passed.
- Packaged manifest reports minimum SDK 36, target SDK 36, and no debuggable flag.
- The explicit EPUB JavaScript bridge retains annotated methods in release builds.
- Cloud backup and device-transfer extraction explicitly exclude app content/settings.
- Five standard-library Python release tests passed.
- GitHub workflow syntax passed actionlint 1.7.12.
- A CI-style build using the existing keystore passed and retained the expected certificate.
- Public source/paths audited with no restricted brand matches; local private fixtures were renamed with content hashes preserved.

Physical retesting of the final three review fixes is deferred at the user's request.
Biometric enrollment and authentication remain an owner-operated check on the phone.

## Artifact

- Path: `dist/Reader-android16.apk`
- Size: 42.39 MiB
- Version: `0.2.0` (version code `2000`)
- SHA-256: `94694974f9febefc90bef4b0f239ba7f8a9c7428c0448b86029574310d3d8b02`

## Device state

The UI test application uses isolated storage and keys, rather than the normal
library/PIN. During testing `stay_on_while_plugged_in` changed from `0` to USB (`2`).
The user disconnected the phone before it could be restored. Restore `0` when the
phone reconnects; this setting only keeps the screen awake while plugged in.
