# MTG Library

Android app to scan Magic: The Gathering cards and keep them in a searchable library.

## Features
- Scan cards with the camera (on-device OCR). Reads name, plus set code and number for the exact printing. Bulk mode adds each card as you swap them.
- Scan straight into a deck. Owned cards aren't duplicated unless you tap "+ Library copy".
- Card data, images and EUR prices from Scryfall.
- Search and filter by name, color, type, mana value, set.
- Pick the exact printing later.
- Views: list, gallery, binder pages, shelves. Rows tinted by card colors.
- Swipe left/right on a card page to move through the list.
- Decks built from owned cards. Shows what you're missing.
- Commander decks: commander color tint, off-color flags, 100-card count, singleton check, partner.
- Foil tracked per copy (normal and foil counts, foil prices). Foil toggle when scanning.
- Theme: System, Light, Dark, Black (AMOLED).
- CSV export and import, with foil column.

## Install
Every push to `main` builds an APK on GitHub Actions and publishes it under Releases.
Download `mtg-library.apk` on the phone and open it. Allow installs from your browser when asked.

Updates install over the old version. Data is kept.

## Notes
- `app/release.keystore` signs the APK so updates keep working. Repo is private; keep it that way or move the key to Actions secrets.
- Scanning reads English card names.
