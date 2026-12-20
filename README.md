# Alya

**A free and open-source music player for Android.**

*Your music. Your way.*

Alya brings streaming music and your local audio library together in one app. Discover music, manage playlists, download tracks for offline listening, customize the player, and follow synchronized lyrics.

- **Platform:** Android 8.0 (API 26) or newer
- **Package:** `com.alya.music`
- **Current source version:** `v1.31.0` (version code `31`)

## Download

Get the latest Android builds from **[GitHub Releases](https://github.com/riy4nk/alya/releases/latest)**.

| Build | Intended devices | Notes |
|---|---|---|
| `Alya.apk` | Devices without Google Mobile Services | FOSS build; Google Cast is not included. |
| `Alya-gms.apk` | Devices with Google Mobile Services | Includes Google Cast support. |

Download the APK, open it on your Android device, and follow the installation prompt. Android may ask you to allow installation from that source.

### Other ways to install

- **[F-Droid](https://f-droid.org/packages/com.alya.music/):** install and receive updates through F-Droid. The F-Droid build does not include Google Cast.
- **[Obtainium](https://github.com/ImranR98/Obtainium):** track releases from this repository and manage updates.

GitHub Releases is the primary place for release notes and published APK files.

## Features

### Music and playback

- Discover songs, albums, artists, playlists, podcasts, charts, and new releases.
- Stream music and play audio files stored on your device.
- Download tracks for offline listening.
- Manage the playback queue, shuffle, repeat, and radio/autoplay.
- Browse local music by folders and edit supported tags.
- Control playback from Android Quick Settings, widgets, and Android Auto.
- Use a sleep timer, playback-speed controls, tempo and pitch adjustment, and skip silence.

### Sound

- 10-band equalizer with 13 presets.
- Preamp, bass boost, surround, and reverb effects.
- Volume normalization and spatial audio options.
- Switch between supported audio outputs, including wired and Bluetooth devices.

### Lyrics

- Synchronized lyrics with word-by-word highlighting.
- Multiple lyric providers and configurable source order.
- Translation and romanization support.
- Customizable lyric size, spacing, alignment, glow, and animation.
- Create and share lyric videos with custom styling.

### Personalization

- Live previews for themes, player styles, mini-player, lyrics, and Home settings.
- Dynamic colors based on album artwork and custom color selection.
- Pure-black dark theme for OLED displays.
- Multiple player designs and seek-bar styles.
- Configurable navigation and Home layouts.

### Library and connected features

- Import playlists from supported music services.
- Listen together with friends in a shared room.
- Listening statistics and yearly recap features.
- Last.fm scrobbling.
- Multiple account support.
- Backup and restore for supported app data.
- In-app release checks and optional beta updates.
- In-app problem reports with diagnostic information.

Feature availability may vary by build variant, device, account, and external service.

## Upgrade notes

Users upgrading from **Alya 9.12.3 or earlier** must follow the one-time signing-key migration before installing a newer version. Back up your data first.

Read **[MIGRATION.md](MIGRATION.md)** for the required steps. Do not uninstall the old version before creating a backup.

## Development

This repository contains the Android application source code.

### Build requirements

- Android Studio with a compatible Android Gradle Plugin
- JDK supported by the project's Gradle configuration
- Android SDK and build tools required by the project

Open the repository in Android Studio and allow Gradle to sync. Build variants are defined in `app/build.gradle.kts`:

- `foss`
- `gms`
- `izzy`

Release and beta builds require the configured release signing credentials. Do not commit signing keys, passwords, API secrets, or local configuration files.

### Versioning

The Android version code and version name are configured in `app/build.gradle.kts`. Release notes displayed by the app are maintained in `app/src/main/assets/changelog.json`.

## Project links

- [Latest release](https://github.com/riy4nk/alya/releases/latest)
- [All releases](https://github.com/riy4nk/alya/releases)
- [Issue tracker](https://github.com/riy4nk/alya/issues)
- [GitHub Discussions](https://github.com/riy4nk/alya/discussions)
- [Roadmap](ROADMAP.md)
- [Translation project on Weblate](https://hosted.weblate.org/engage/alya/)
- [WhatsApp announcement channel](https://whatsapp.com/channel/0029VbDTBZy8F2pEkp0ERZ2Y)

## Credits

Alya builds on the work of open-source projects and their maintainers. We are grateful to the projects that inspired and support its development.

### Main inspirations

| Project | Authors |
|---|---|
| [InnerTune](https://github.com/z-huang) | Zion Huang and contributors |
| [OuterTune](https://github.com/DD3Boh) | Davide Garberi and contributors |
| [Metrolist](https://github.com/mostafaalagamy) | Mo Agamy and contributors |

### Libraries and integrations

The application also uses and integrates with projects and services including Better Lyrics, LRCLIB, KuGou, metroserver, MusicRecognizer, AlyaExtractor, and Last.fm. See the source code and dependency declarations for the complete and version-specific details.

## License

Alya is distributed under the **[GNU General Public License v3.0](LICENSE)**.

If you distribute Alya or a modified build, comply with the GPL-3.0 terms, including the applicable source-code and license-notice requirements.

## Disclaimer

Alya is an independent project and is not affiliated with, funded by, authorized by, endorsed by, or associated with YouTube, Google LLC, or their affiliates. All third-party trademarks and service marks belong to their respective owners.

---

Maintained independently by the Alya project.
