# Irani Dabire Application (Iranian script application )

# This project is a non-commercial and public project, and any commercial use of it by anyone is prohibited and illegal.

# Note: This app was made by SanssAK, and like any other project it undoubtedly has bugs and shortcomings. Therefore, please do not download the APK file of the app in this repository, because the stable version of this app can be downloaded from the public repository, Bazaar, and Myket. In this repository, the app file is always under review for bug fixes, security weakness fixes, and upgrades. If you want to download the app, please download it only from the official sources mentioned, such as the Dabire Irani Telegram channel @dabireirani, Bazaar, Myket, the public repository dedicated to app downloads, or ssanssak.ir.

# This app does not send any sensitive user data to any server. The data taken from the user includes word and dictionary information, which requires email registration, and this information is sent to the aforementioned repository so others can use it. Also, in the online and offline public forum, the user can grant the app access to contacts. Contacts are synced and remain on the user's device and are not sent to any server. So if you use the public forum, etc. on multiple devices, granting contacts access on each device is optional, and because contacts remain only on your device, contacts are not synced across devices. This app uses Google Firestore, Cloudflare, and Telegram. If you have any doubts, you can inspect the app's code.

Bazaar: https://cafebazaar.ir/app/irani.script.keyboards

Myket: https://myket.ir/app/irani.script.keyboards

GitHub (download): https://github.com/ssanssak-hub/Ancient-Iranian-script-download-

GitHub (source code): https://github.com/ssanssak-hub/Persian-font-keyboard

Website: https://ssanssak.ir

Telegram: https://t.me/dabireirani

# Chef's recommendation: for the translation engine, use tiny translate; for the speech engine, use Piper ONNX models such as Amir or Hanieh; for the speech-to-text engine, use the tinyasr en-fa model; for AI, it depends on the device's technical specifications; my recommendation is Gemma 4 (4 billion parameters) + a personal API key; for the font irani_dAbirI.ttf, which is the app's default font, + the phone's default font. To download from YouTube, you need cookies, and these cookies will be on your own device and will never be sent to any server or database.

# Transparency: The permission "usesCleartextTraffic=true" is used only for live streaming of TV and radio networks.

# Warning: The creator of this app has no responsibility for malicious modifications in unofficial versions that may be released by others. We emphasize that your data is not at risk if you use the official stable versions.

# Invitation to collaborate: We invite programmers, history students and professors, and knowledgeable and capable people interested in Iran's history and culture to collaborate with us so that we can contribute, however small, to keeping Iran's culture and history alive.

Android app Dabire Irani for writing, designing text, and working with Iranian scripts and dabirehs.

## Some of the app's features

- **Writing and script:** app keyboard, script conversion, alphabet table of dabirehs, handwriting, font download, and font creation/editing
- **Vocabulary:** personal and shared dictionary, learning, review cards, quizzes, and games
- **Translation:** text, file, image, camera (AR), and conversation translation
- **Audio and video:** speech-to-text, text-to-speech, subtitles, dubbing, and audio studio
- **Image:** photo editing, free design, stickers, emoji, QR, document scanning, and PDF export
- **Other:** discussion forum (online and offline), Inscriptions Hall (VR), TV and radio, printing, and app lock

The list of screens and buttons is in [SCREENS.md](SCREENS.md).

## Repository structure

| Path | Content |
|---|---|
| `PersianFontKeyboard/app` | Android app |
| `PersianFontKeyboard/music-engine` | Music engine module |
| `PersianFontKeyboard/tvradio-module` | Downloadable TV and radio module |
| `central-bot` | Central bot Worker ([guide](central-bot/README-fa.md)) |
| `cloudflare-worker` | Cloudflare Worker |
| `.github/workflows` | Build, test, and automated release |

## Building the app

Prerequisites:

- JDK 17 or higher
- Gradle 9 (compatible with Android Gradle Plugin 9.5)
- Android SDK 37.1
- NDK `27.0.12077973` and CMake `3.22.1`

```bash
git clone https://github.com/ssanssak-hub/Persian-font-keyboard.git
cd Persian-font-keyboard/PersianFontKeyboard
gradle assembleDebug
```

Minimum Android version: 7 (API 24). Some features work only on 64-bit devices or newer Android versions.

## License

The code of this project is released under the [GNU GPL v3.0](LICENSE) license.

## Third-party libraries

Each library has its own license. Pay attention to these before release:

- `youtubedl-android`: GPL-3.0 license
- `ffmpeg-kit-full`: LGPL-3.0 license
- Samsung S Pen SDK and Google services (ML Kit, Play Services, Firebase): proprietary terms of use

# SanssAK © 2026-2027
