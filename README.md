# MTG Library

Android app to scan Magic: The Gathering cards and keep them in a searchable library.

## Features
- Scan card names with the camera (on-device OCR). Bulk mode adds each card as you swap them.
- Card data, images and EUR prices from Scryfall.
- Search and filter by name, color, type, mana value, set.
- Pick the exact printing later.
- Decks built from owned cards. Shows what you're missing.
- CSV export and import.

## Install
Every push to `main` builds an APK on GitHub Actions and publishes it under Releases.
Download `mtg-library.apk` on the phone and open it. Allow installs from your browser when asked.

Updates install over the old version. Data is kept.

## Notes
- `app/release.keystore` signs the APK so updates keep working. Repo is private; keep it that way or move the key to Actions secrets.
- Scanning reads English card names.
