# Tidy

An Android app that sorts messy folders. It shows what will move before anything does, and every move can be undone for 30 days.

[Download the latest APK](https://github.com/Chimexx/tidy/raw/builds/Tidy.apk) (Android 11 or later)

## What it does

- **Sorts folders by rules.** Downloads, Screenshots, Documents or any folder you pick. The higher rule wins.
- **Sorts songs by genre.** It looks up each new artist online once (Apple's music search, then MusicBrainz) and remembers the answer. Your own choice always wins. Only the artist and song name are sent.
- **Finds memes** from plain clues: a caption bar, where the picture came from, no camera details. Anything unclear waits under "Not sure".
- **Clears duplicates.** It keeps the sharpest or original version, says why, and takes "(1)" and "- Copy" off the name. Edited photos and bursts are left to you.
- **Moves files your way.** Pick a folder and where its files go. Take everything, a type, an ending such as .docx, a word in the name, or files you pick. Keep it as a rule if you like.
- **Lists what no rule wanted.** Tick several files, look inside them, then move or delete them together. Or go one at a time.
- **Sorts by type.** Lists every .apk, .mp4, .pdf and so on across the phone, moves the ones you tick, then offers to keep that as a rule.
- **Clears empty folders** all at once.
- **Exports your rules** to a file, and imports them on another phone.
- **Merges folders.** Tick several, choose the one that stays, and undo it if you change your mind.
- **Lets you look first.** See a picture or play a song before choosing where it goes.
- **Sorts by itself** when files arrive or every night, once you turn that on.

Nothing is overwritten. Deleted files wait 30 days in Trash. WhatsApp is left alone unless you set it up in Settings, and then its files are copied so chats still open them.

## How it is built

- `core/` is the sorting engine in plain Kotlin: rules, moving, history, duplicates, memes and genres.
- `app/` is the Android app, in Jetpack Compose.
- `.github/workflows/build.yml` runs on every push. It tests the engine and app, draws every screen, then installs the APK on an emulated phone and uses it (`tools/phone_test.py`). The newest APK and pictures go to the `builds` branch.

```
./gradlew :core:test                # engine
./gradlew :app:testDebugUnitTest    # app and screens
./gradlew :app:assembleRelease      # the APK
```

`app/personal.keystore` signs personal builds so that each one installs over the last. It is public, so make a private key before putting Tidy on a store.

The Onest typeface is used under the [SIL Open Font License](docs/Onest-OFL.txt).
