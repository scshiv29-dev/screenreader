# Reader

A personal, offline-first **Android 16 / API 36** reader for PDF and EPUB books and
image-based ZIP/CBZ comics. Reading uses animated book-style page turns instead of
a continuous image feed.

## Install

The ready-to-install personal build is **`dist/Reader-android16.apk`**.
Published APKs will be available from [GitHub Releases](https://github.com/scshiv29-dev/screenreader/releases).

Copy it to your phone and open it to install. Allow installation from the file manager
when Android asks. The package is `com.readerh.app` and requires
Android 16 or newer. The release APK is non-debuggable and uses the same local signing
identity as the earlier development build, so it can be installed as an update.

For ongoing updates, install [Obtainium](https://github.com/ImranR98/Obtainium/releases/latest)
and use **Reader information → Set up Obtainium updates**, or add this repository
directly in Obtainium: `https://github.com/scshiv29-dev/screenreader`.

## Use it

### Books

1. Open Reader and choose **Import books**.
2. Select one or more PDF or EPUB files through Android's document picker.
3. Wait for copying, validation, and cover preparation to finish.
4. Tap a cover to read. **Continue reading** restores your last position.

Library search matches title and author. A document's three-dot menu lets you add a
favorite or remove its imported copy. Your original selected file is not modified.

### Private Library

1. **Press and hold the “Reader” title** at the top of the Books screen.
2. Create your own 4–8 digit app PIN the first time.
3. Choose **Import archive** and select a ZIP or CBZ. PDFs and EPUBs can also be
   imported into the private section when appropriate.
4. Read after the complete import has finished.

The private library has its own search, history, favorites, and reader preferences.
For archives containing `meta.json`, it recovers gallery IDs, titles, artists/groups,
and tags; search can find an already-imported gallery by its number.

Open the private section's settings to enable supported fingerprint/face authentication
or change the app PIN. The lock icon immediately returns to Books. Backgrounding the
app locks the private session. Private windows block screenshots and recent-app
previews. There is no preset user PIN: instrumented tests use separate test storage
and separate cryptographic keys.

### Download by number, title, or link

Unlock Private Library and tap the **download arrow** in its top bar.
Paste a full HTTPS gallery link (`https://gallery.example/g/123/`), or enter a website
and a number or title. Reader remembers the website on this device: next time a number
opens its gallery and a title opens the site's search results. Select the gallery,
sign in on the site if prompted, choose its ZIP download, then tap **Save ZIP**.
Reader opens the complete, checked archive and keeps it for offline reading.

Keep the download window in the foreground. Leaving the app cancels the transfer and
locks Private Library. Its website session is separate from the phone browser and the
offline EPUB viewer. **Forget website and sign-in** is on the lookup screen. HTTPS
file downloads on the site or its subdomains and files generated in the website window
are supported. The site controls account access and availability of its ZIP export.

### Reading controls

- Swipe horizontally, or use the previous/next buttons, to turn a page.
- Tap the reading page to show or hide controls.
- Pinch PDFs and comic pages to zoom; drag a zoomed page to pan.
- Tap the position indicator to jump to a page.
- Use the bookmark icon to save the current position.
- The grid icon opens page thumbnails/bookmarks, or EPUB chapters/bookmarks.
- Reader settings offer Auto/Single/Spread layout, reading direction, Paper/Sepia/Night
  surroundings, fit-page/fit-width for fixed pages, and EPUB text size.
- Private Library defaults to right-moving forward turns. Use **Reader settings → Page-turn motion** to choose Right, Left, or Match reading independently of page order.
- System animation preferences are respected.

EPUB page counts are chapter-relative and reflow with text size and available width.
Reading direction changes controls and spread placement, while archive page order
always follows the stored page manifest. PDF/image colors retain the original content.

## Manual-import scope

Books are imported from files. Private Library supports both file imports and
interactive downloads from a compatible gallery website of your choice.

Imported files live in app-internal storage. Native PDF rendering and image decoding
use a bounded nearby-page cache. EPUBs use an isolated, per-book virtual HTTPS origin:
the app serves chapter HTML, images, fonts, and styles locally and rejects external
resource requests. Internet access is also used when you explicitly open the private
gallery website. Downloaded pages, searches and account details do not appear in Books.

ZIP/CBZ import supports JPEG, PNG, and WebP together. Numeric/natural sorting handles
unpadded filenames such as `1.jpg`, `2.jpg`, and `10.webp`. Repeated image bytes remain
distinct numbered pages. Duplicate paths, ambiguous numeric pages, broken metadata,
missing expected pages, and unsupported files report an import error. Password-protected
PDFs should be imported as unlocked copies.

## Build from source

Requirements: JDK 17 or newer, Android SDK platform 36, and Android build tools.
The Gradle wrapper downloads Gradle 8.11.1 automatically.

```powershell
.\gradlew.bat --no-daemon :app:assembleRelease :app:testDebugUnitTest
```

The output is `app/build/outputs/apk/release/app-release.apk`. Android Studio users
can point `local.properties` at their SDK. This workspace is also configured with
an ignored project-local SDK under `.tooling/android-sdk`.

## GitHub publication

The repository includes an **Android checks** workflow and a **Signed Android release**
workflow. Publishing a stable `v*` tag creates a signed APK release with Obtainium and
version metadata. The existing signing identity is supplied through configured GitHub
secrets, and the certificate fingerprint is verified before publication.

See [docs/publishing.md](docs/publishing.md) for source publication, tagging, signing
secret setup, and update instructions.

### Verification

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest
.\gradlew.bat --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest
```

The JVM suite checks archive ordering, mixed formats, metadata, repeated pages,
EPUB spine/resource resolution, path boundaries, and cover/spread navigation. When
the user's private ZIP fixtures are present, it also checks their exact 37/39/47/65
page manifests. Those archives are excluded from the shipped APK and version control.

The instrumented application uses separate files, database, settings, PIN, and
Android Keystore aliases. It exercises real PDF/image rendering, EPUB pagination and
position restoration, bookmarks, private routing, and background locking. The latest
test source also checks same-page jumps, cross-chapter fragment links, and invalidation
of in-flight PIN checks.

Earlier on-device checks passed on the connected Android 16 phone. The final review
fixes are build-checked locally; their expanded phone retest is pending because the
user disconnected the device to test the finished APK later. See `docs/verification.md`.

### Restore the phone's testing setting

USB stay-awake was temporarily enabled during device checks. The original value was
`0`. The phone was disconnected before restoration, so turn **Stay awake** off in
Developer options when convenient, or run this after reconnecting:

```powershell
adb shell settings put global stay_on_while_plugged_in 0
```
