---
name: Reader
description: A cool, cover-led native Android Material 3 proofing desk.
colors:
  light-primary: "#3759C7"
  light-on-primary: "#FFFFFF"
  light-primary-container: "#E1E8FF"
  light-on-primary-container: "#142A6B"
  light-secondary: "#53617D"
  light-secondary-container: "#E5EAF4"
  light-surface: "#F7F8FC"
  light-background: "#F7F8FC"
  light-on-surface: "#1A2234"
  light-on-surface-variant: "#505B70"
  light-outline: "#747E92"
  light-outline-variant: "#D9DFEB"
  dark-primary: "#B2C3FF"
  dark-on-primary: "#183079"
  dark-primary-container: "#2A439D"
  dark-on-primary-container: "#E1E8FF"
  dark-secondary: "#C0CAE0"
  dark-secondary-container: "#303B50"
  dark-surface: "#111722"
  dark-background: "#111722"
  dark-on-surface: "#E5EAF4"
  dark-on-surface-variant: "#B6C0D3"
  dark-outline: "#8C97AE"
  dark-outline-variant: "#374256"
  reader-paper-canvas: "#EAEFF7"
  reader-sepia-canvas: "#E9DDC5"
  reader-night-canvas: "#0D121B"
  epub-paper: "#FFFEFB"
  epub-sepia: "#F3E7D0"
  epub-night: "#171D28"
  epub-ink: "#202633"
  epub-night-ink: "#E5EAF4"
---

# Design System: Reader

## Overview

**Creative North Star: "The proofing desk"**

A cool, legible Android Material 3 work surface: covers establish reading continuity, blue marks actions and progress, and native controls frame the document. The next read leads the library; the page leads the reader. This is a local-import reading interface with restrained catalog density.

The built contract in `LibraryScreen.kt` identifies grounded candidate 6, seed `bc8406c9`. Product context comes from `PRODUCT.md` and `docs/implementation-brief.md`; implementation references below are relative to `app/src/main/java/com/readerh/app/`.

**Evidence:** `.tooling/screenshots/library-phone.png` shows the dark library; `pdf-phone.png` shows a light reader with an original fitted PDF; `epub-first.png` and `epub-phone.png` show successive Paper-theme EPUB columns. These are generated-sample, portrait-only captures. Wide-window rendering and physical biometric validation are not established by this evidence.

**Finish status, supplied by the prior reviewer:** THESIS, OWN-WORLD, STORY, FIRST VIEWPORT and FORM were verified. Authentication lock-generation, unchanged-page-jump and cross-chapter-anchor source repairs were accepted; device retesting of those latest repairs is deferred because the phone was disconnected.

## Colors

The frontmatter records the explicit roles in `ui/ReaderTheme.kt`, the reading canvas colors in `reader/ReaderScreen.kt`, and EPUB paper/ink colors in `reader/EpubHtml.kt`.

- **Primary:** proofing blue in light mode, pale blue in dark mode; action icons, page position and progress use this family. Primary containers distinguish the continue-reading card and import FAB.
- **Secondary:** muted slate supports secondary controls; secondary containers hold cover fallbacks, page thumbnails, import status and the selected chapter.
- **Neutral:** cool surface/background roles support the shell; on-surface roles separate titles from supporting metadata; outline roles provide native field and chip boundaries.
- **Reading:** Paper, Sepia and Night have separate surrounding canvases and EPUB paper surfaces. EPUB links use the matching light/dark primary. PDF/image pixels retain their source colors.

Library light/dark follows the system. Reader chrome uses the dark scheme only for Night; Paper and Sepia use light chrome. Roles not explicitly overridden, including error and additional Material surface roles, retain the Material 3 color-scheme factory defaults.

## Typography

`ReaderTheme` leaves Material 3 typography and the Android default font family intact; there is no custom UI font asset or bespoke type scale.

- **Headline medium/small:** first-import messaging, collection headings and sheet headings.
- **Title large/medium/small:** toolbar and resume titles, continuity heading, cover titles and settings labels. Authored emphasis uses Medium (500) and SemiBold (600).
- **Body large/medium/small:** guidance, reading position and supporting metadata.
- **Label large/medium/small:** actions, format/chapter/page metadata and cover fallbacks.

EPUB content has a generic-serif baseline with retained document styles, a reading-size setting of 14–30 multiplied by Android font scale, body line height 1.65 and heading line height 1.25. This reading typography is distinct from native UI labels. Typography embedded in a PDF remains part of that document.

## Layout

- **Library:** inset-aware scaffold, contextual toolbar, full-span continue-reading card, collection heading/Favorites chip, search, then covers. Continuity appears when the scoped library has a previously opened item and search/favorites filtering is inactive. The single extended import FAB sits at the bottom end and yields to import progress.
- **Cover grid:** adaptive minimum cell width (148 dp), side padding (20 dp), horizontal gaps (16 dp), vertical gaps (20 dp), and bottom clearance (112 dp). The resume card pairs a fitted cover (92 × 138 dp) with title, position, progress and Resume.
- **Reader:** safe drawing insets surround a stable page viewport, reserving 56 dp above and 60 dp below. Tapping hides the top/bottom controls without changing that viewport. The title truncates to one line; position and navigation remain in the bottom bar.
- **Adaptive rules:** Auto requests a spread at a measured reader width of at least 600 dp; Single and Spread are explicit settings. Fixed first pages stay single, and wide fixed pages (width at least 1.3 × height) suppress paired display. Right-to-left reverses facing-page order and directional controls. These are code-defined rules, not wide-screen screenshot validation.
- **Panels:** options scroll and chip groups wrap in `FlowRow`. Navigation uses chapter/bookmark lists or an adaptive thumbnail grid (96 dp minimum cells, 12 dp gaps); list/grid height is capped at 440 dp and respects navigation-bar insets. Library search also accounts for the keyboard.

## Elevation & Depth

Depth comes primarily from tonal separation: blue continuity surfaces, slate cover mounts and native Material sheets/dialogs. Reader bars use nearly opaque surface color (98%) and tonal elevation (2 dp). The leaf turn adds moving-edge shadow and face shading only during navigation; it does not introduce a decorative shadow language for library items.

## Shapes

Soft native shapes frame rectangular documents: resume cards use 20 dp corners, search/import-status surfaces 16 dp, grid covers 10 dp and resume covers 8 dp. Cover frames are 2:3 and fit the complete source image inside a secondary-container mount. Reader pages retain their original bounds. Buttons, chips, dialogs and sheets otherwise inherit Material 3 shapes.

## Components

- **Native controls:** outlined Material icons, `IconButton`, text/outlined buttons, filter chips, outlined fields, tabs, switches and sliders. Icon controls use Material 48 dp interaction sizing; document menus explicitly use 48 dp and biometric entry has a 48 dp minimum height. Keep visible labels, content descriptions, selected states and boundary-disabled page buttons.
- **Library items:** fitted imported covers or native format-icon fallbacks, title/author/format hierarchy, a favorite indicator, document-action menu and remembered progress. Titles truncate rather than competing with the cover.
- **Private entry:** press and hold the Reader title; its semantic long-press label exposes the action to accessibility. A native secure dialog provides masked app-PIN entry and optional biometric access. The private library reuses the same visual grammar with scoped search/history, settings and Lock actions; Back locks it. Biometric availability controls the settings switch, but physical authentication is not validated by the supplied captures.
- **Fixed-page reader:** native PDF/image bitmaps are centered and aspect-fitted using the smaller width/height scale, preserving complete page content. Fit page resets the transform; Fit width and pinch/pan operate within a 1×–5× zoom range. Spreads retain a narrow gutter.
- **EPUB reader:** the local Android WebView receives measured viewport dimensions converted to CSS pixels and one or two columns. Content has 24 CSS-pixel margins; images are contained, long preformatted text wraps, and headings avoid separating from following content. Pagination reports chapter-relative page counts and restores a relative position after reflow. Chapter links carry anchors into the destination chapter. The 29-page sample count is not a universal book count.
- **Leaf motion:** `reader/FlipAnimation.kt` rotates a snapshot leaf around its binding through 180°, with the facing page on the reverse in spreads. Motion can follow reading direction or explicitly move Left/Right; Private Library defaults to Right, including existing installs without a saved motion preference. Page order and controls retain reading direction. `ReaderScreen.kt` waits for the destination before a 360 ms `FastOutSlowInEasing` turn; the reading-animation switch and Android animator-disable setting are respected. Selecting the unchanged destination dismisses navigation without starting a turn.

## Do's and Don'ts

- **Do** preserve the content-first hierarchy, native control grammar and semantic color roles.
- **Do** keep fixed-page fitting distinct from EPUB reflow and chapter-relative pagination.
- **Do** maintain scoped private entry/state and honor system font scale, insets and animation settings.
- **Don't** crop, stretch or recolor original fixed pages to match the interface theme.
- **Don't** promote generated sample covers, document lettering or device overlays into app assets.
- **Don't** treat portrait evidence as wide-screen, physical-biometric or latest-repair device validation.
