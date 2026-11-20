# Manual-import Android reader

The confirmed baseline is a personal Android 16 APK with offline PDF/EPUB Books and a hidden PIN/biometric-gated image-archive library. The private entry is a long press on the Reader title. Imported documents remain in the app sandbox; the APK contains no user-supplied books or galleries.

## Interface direction

The assigned grounded direction is **the proofing desk** (direction seed `bc8406c9`, grounded candidate 6): a cool, legible Material 3 work surface with blue action markers, cover-led reading continuity, and restrained catalog density. Reading pages own the viewport. Native controls, 48 dp targets, predictive Back, safe insets, font scaling, and first-class light/dark schemes remain authoritative.

Grounded candidates considered: field index, transit reading folio, screen-print registration sheet, archival contact sheet, annotated document stand, proofing desk, and pocket reference manual. The proofing desk carries both a sparse first import and a populated library without implying source discovery or cloud service capabilities.

## Structure

- Library: contextual top bar, a continue-reading card, search/filter controls, an adaptive cover grid, and one import action.
- Private: same library grammar behind a discreet authenticated entry; private content and history stay scoped to that library.
- Reader: original PDF/image pages or reflowable EPUB columns, inset-aware floating controls, bookmark and position tools, and a single purposeful leaf-turn animation.
- EPUB positions are chapter-relative, not promises of fixed print page counts.
- Private Library has an explicit right-turn motion default; page order and reading-direction controls remain independently configurable.
- GitHub Releases provide signed APK updates through Obtainium, using the existing signing identity stored in repository secrets.

## Completion checks

Compile and assemble the API 36 APK; run ordering, metadata, EPUB, and path-boundary tests; verify private routing/lifecycle and actual rendering on an available Android runtime. Record executed checks and any runtime-access limitation honestly.
