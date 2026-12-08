# MTG Library

Android app to scan Magic: The Gathering cards and keep them in a searchable library, plus a Windows app that syncs with it over home Wi-Fi.

## Features
- Scan cards with the camera (on-device OCR). Reads name, plus set code and number for the exact printing. Bulk mode adds each card as you swap them. Without Bulk, tap Printing to pick the edition before adding.
- Portuguese and German cards scan too. They are saved as the English card.
- Scan straight into a deck. Owned cards aren't duplicated unless you tap "+ Library copy".
- Card data, images and prices from Scryfall: Cardmarket (EUR) and TCGplayer (USD), normal and foil. Pick the main currency for totals and sorting.
- Price history: prices are saved once a day (phone in the background, PC while open; both share them). Each card has a price graph. Value history shows what your current cards were worth each day.
- Search and filter by name (or rules text, with the "Search rules text" switch), color, type, subtype of any type (Aura, Equipment, Elf, Forest…), role (ramp, card draw, removal, board wipe, tutor, from Scryfall tags), mana value, set, power and toughness. Sort by power. Creatures show P/T.
- Pick the exact printing later. Search printings by set, code, number or year. Move all copies or only some, so one stack can hold many editions.
- Views: list, gallery, binder pages, shelves. Rows tinted by card colors.
- Swipe left/right on a card page to move through the list.
- Decks with main, sideboard and maybeboard. Search inside a deck. Shows what you're missing and what's shared: a card you own fewer copies of than your decks need is flagged "shared".
- Missing cards list with cost to finish. Copy it, or add it all to your wishlist.
- Deck dashboard (all formats):
  - Combos from Commander Spellbook: in the deck, one card away (shows if you own it), and combos your library could build.
  - Power level (Commander): bracket estimate with Game Changers, mass land denial, extra turns and two-card combos. Set a target bracket to see what breaks it.
  - Roles: ramp, draw, removal, wipes, counters, tutors, protection, lands, with common Commander aims.
  - Theme: how much of the deck fits the commander, top themes and creature types. Link to the commander on EDHREC.
  - Curve, types, mana symbols, value.
  - Upgrades from your library: cards you own that fill a gap or fit the theme, ranked by EDHREC popularity.
- Playtest a deck (phone and PC): goldfish table with opening hand, London mulligan (first one free in Commander), draw, play, tap, counters, tokens, graveyard, exile, command zone, life and undo.
- Formats: Casual, Standard, Pioneer, Modern, Legacy, Vintage, Pauper, Commander. Flags banned and not-legal cards, copy limits and deck size.
- Add cards with search and filters (color, type, mana value, commander colors, legal only), from your library or all cards.
- Pick the commander when you create the deck. Duplicate decks.
- Export a deck as text (Moxfield/Archidekt/Arena format). Share on the phone, copy on the PC.
- Flip two-faced cards on the card page to see the back.
- Import decks: official precons (MTGJSON catalog, exact printings, commander set) or a pasted list (Moxfield/Archidekt/Arena), sideboard and maybeboard included. Choose to add the cards to the library or not.
- Multi-select: long-press (phone) or Ctrl/Shift-click (PC), then New deck, Add to deck, Mark foil or Remove.
- Commander decks: commander color tint, off-color flags, 100-card count, singleton check, partner.
- Foil tracked per copy (normal and foil counts, foil prices). Foil toggle when scanning.
- Theme: System, Light, Dark, Black (AMOLED).
- CSV export and import, with foil column. Export saves only the cards that match the current search and filters.
- Trade with friends nearby, phone to phone (Bluetooth and Wi-Fi, no internet). Mark cards For trade to fill your binder, keep a wishlist (a card leaves it when a copy enters your library), scan a friend's code once, then reconnect from Friends. Send offers, counters or one-sided gifts. Agreed trades stay Pending and their cards stay locked and highlighted until you mark them traded. Then your library updates. Optional: show your whole library in a trade, not just the binder. Share your whole library with a friend (switch per friend in Friends); their copy stays on your phone to browse offline and updates each time you connect.
- Staged binders: import a friend's CSV export to browse their cards and see which are on your wishlist. Your library and binder are not touched. Clear it any time.
- PC scan with a webcam (Scan page). Reads the name and set code like the phone, adds to the library or a deck, with auto-add, foil, +1 and undo. The text reader (4 MB) downloads on first use.
- Windows app: library, decks, views, editing. Trade page with binder, wishlist, staged binders and trade history; mark For trade, edit the wishlist, mark trades as traded or cancel them. Trade data and staged binders sync with the phone. Friends tab shows libraries friends shared with your phone; mark cards you want to add them to the wishlist. Live sync with the phone on the same Wi-Fi while the phone app is open (pair once with a 6-digit code). Only changes are sent; newest change wins.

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
- `./gradlew :desktop:test` runs the shared logic tests (filters, playtest, sync, import, scan text). CI runs them before each release.
