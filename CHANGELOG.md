# Changelog

Release notes for the Android companion app. The 0.3 series consists of development builds.

## 0.3.18

- Browse every available X20 catalogue category and page. The All view deduplicates entries and supports searching by name or exact face ID.
- Use a supported downloaded or local X20 BIN as a template in the studio. The editor extracts the full-size background and lets you set the X20’s clock, optional fields and composition before creating a photo face.

## 0.3.17

- Added value scales, a dashed average line when it fits the chart, and peak and average summaries to Health charts.
- Used the saved step and calorie goals as chart ceilings. Tap a value above the ceiling to see the full reading. The calorie goal starts at 500 kcal and can be changed in **More → Daily goal**.
- Added unit coverage for missing and zero readings, single-reading charts, and values above a goal. The APK, 78 unit tests and Android lint passed.

## 0.3.16

- Introduced the graphite dashboard with connection status, battery, daily steps and shortcuts to Health and Sleep.
- Gave Sleep its own day selector, stage chart, interval details and previous-night list.
- Organized the photo face studio into Background, Composition and Text, with an Alpine lake preset and a pinned X20 install action.

## 0.3.15

- Added background presets, drag and zoom, quarter-turn rotation, shading, a color ring and custom colors.
- Added local GIF preview and frame selection for a still photo face.

## 0.3.14

- Added the photo face builder with a round preview, clock color and position, and two optional watch fields.
- Added a Bluetooth calls setup shortcut that opens Android pairing settings.

## 0.3.11–0.3.13

- Added detailed sleep stages, previous-night import and tap-to-inspect measurements directly on charts.
- Added available schedule settings and history imports for heart rate and SpO₂.
- Fixed checksum byte order on the reported X20 revision and added catalogue slot registration, activation and readback.

## 0.3.4–0.3.10

- Added installed-slot inspection, local previews, checked BIN imports and a MoYoung catalogue browser.
- Added on-phone downloads and installation after the watch passes compatibility checks.
- Improved compatibility responses, package-size checks, file transfer pacing and failure reporting.

## 0.3.0–0.3.3

- Introduced the five-tab interface, local history, charting, optional background sync and basic watch controls.
- Added read-only startup and explicit notification forwarding after an early report of X20 restarts.
- Added reconnect settings, a weather schedule, per-app notification rules, quiet hours, camera countdowns and GPS walk history with GPX export.
