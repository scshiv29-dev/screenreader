# Reader

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

Kotlin and Jetpack Compose, following the implementation plan approved in the conversation. Android 16 / API 36 is the minimum, compile, and target platform. Native PDF and image rendering; local Android storage and Room persistence.

## Users

A single person reading their own imported books and comic archives on an Android 16 phone, with layouts that also adapt to wider windows and tablets.

## Product Purpose

Make PDFs, EPUB books, and image-based comic archives comfortable to read with book-style page turns, correct page ordering, remembered progress, and reliable offline access.

## Operating Context

The user imports local files through Android's document picker or saves a ZIP offered by a configured gallery website inside the unlocked Private Library. Books and private comics have separate libraries, searches, reading histories, and preferences. The app opens in Books. A discreet entry unlocks the private library using an app PIN or optional biometrics.

## Capabilities and Constraints

- Import PDFs and EPUBs into Books; import ZIP/CBZ image archives into the private library.
- Complete local import and validate a document before making it readable.
- Preserve numeric page ordering across JPEG, PNG, and WebP entries, including mixed formats and repeated image bytes.
- Animated book-style page turns, page navigation, bookmarks, zoom/pan for fixed pages, and adaptive single/two-page layouts.
- EPUB chapters are reflowable; preserve chapter-relative reading position as pagination changes.
- Store imported content offline in app-internal storage.
- Private-library PIN/biometric gate, background relocking, secure private-screen previews, and separate reading state.
- Deliver an installable personal APK for Android 16.
- Books use manual imports. After unlocking Private Library, a user can enter a gallery link, number or title, sign in on the configured site, and save a ZIP offered by the site for offline reading. The hostname is configured on-device.
- Private Library defaults to right-moving forward page turns independently of saved reading direction.
- Signed APKs are distributed from GitHub Releases and tracked through Obtainium.

## Evidence on Hand

`private-library-test-data/` contains four excluded, local ZIP fixtures with 37, 39, 47, and 65 numbered pages. They contain `meta.json`, unpadded numeric image filenames, JPEG/WebP/PNG images, and identical images at distinct page numbers. These local files are excluded from public source and release APKs.

## Product Principles

1. Reading content is the focal point; controls recede while reading.
2. Stable page order and offline continuity take precedence over source automation.
3. Books and private content are separated throughout storage queries and navigation.
4. Android-native controls, accessibility, gestures, insets, and lifecycle behavior govern the interface.
5. Imports are transactional: incomplete or invalid documents do not appear as readable items.
