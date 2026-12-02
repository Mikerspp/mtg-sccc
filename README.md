# MTG Library

Android app to scan Magic: The Gathering cards and keep them in a searchable library, plus a Windows app that syncs with it over home Wi-Fi.

## Features
- Scan cards with the camera (on-device OCR). Reads name, plus set code and number for the exact printing. Bulk mode adds each card as you swap them.
- Scan straight into a deck. Owned cards aren't duplicated unless you tap "+ Library copy".
- Card data, images and prices from Scryfall: Cardmarket (EUR) and TCGplayer (USD), normal and foil. Pick the main currency for totals and sorting.
- Price history: prices are saved once a day (phone in the background, PC while open; both share them). Each card has a price graph. Value history shows what your current cards were worth each day.
- Search and filter by name, color, type, subtype of any type (Aura, Equipment, Elf, Forest…), role (ramp, card draw, removal, board wipe, tutor, from Scryfall tags), mana value, set.
- Pick the exact printing later.
- Views: list, gallery, binder pages, shelves. Rows tinted by card colors.
- Swipe left/right on a card page to move through the list.
- Decks built from owned cards. Shows what you're missing. Search inside a deck.
- Import decks: official precons (MTGJSON catalog, exact printings, commander set) or a pasted list (Moxfield/Archidekt/Arena). Choose to add the cards to the library or not.
- Multi-select: long-press (phone) or Ctrl/Shift-click (PC), then New deck, Add to deck, Mark foil or Remove.
- Commander decks: commander color tint, off-color flags, 100-card count, singleton check, partner.
- Foil tracked per copy (normal and foil counts, foil prices). Foil toggle when scanning.
- Theme: System, Light, Dark, Black (AMOLED).
- CSV export and import, with foil column. Export saves only the cards that match the current search and filters.
- Trade with friends nearby, phone to phone (Bluetooth and Wi-Fi, no internet). Mark cards For trade to fill your binder, keep a wishlist (a card leaves it when a copy enters your library), scan a friend's code once, then reconnect from Friends. Share your whole library with a friend (switch per friend); their copy stays in Friends to browse offline and updates each time you connect. Send offers, counters or one-sided gifts. Agreed trades stay Pending and their cards stay locked and highlighted until you mark them traded. Then your library updates.
- Windows app: library, decks, views, editing. Trade page with binder, wishlist and trade history; mark For trade, edit the wishlist, mark trades as traded or cancel them. Trade data syncs with the phone. Live sync with the phone on the same Wi-Fi while the phone app is open (pair once with a 6-digit code). Only changes are sent; newest change wins.

## Install
Every push to `main` builds the APK and the Windows installer on GitHub Actions and publishes both under Releases.
- Phone: download `mtg-library.apk` and open it. Allow installs from your browser when asked.
- PC: download `mtg-library-setup.msi` and run it. Allow it in Windows Firewall on private networks.

## Layout
- `app/` Android app
- `desktop/` Windows app (Compose Desktop)
- `shared/src/` code both apps compile: models, Scryfall client, CSV, sync format, card views

Updates install over the old version. Data is kept.

## Notes
- `app/release.keystore` signs the APK so updates keep working. Repo is private; keep it that way or move the key to Actions secrets.
- Scanning reads English card names.
