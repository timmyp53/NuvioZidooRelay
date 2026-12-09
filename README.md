<div align="center">



# Nuvio Zidoo Relay



**Play NuvioTV video files in Zidoo's native player, with Skip Intro and Skip Credits buttons.**



![Platform](https://img.shields.io/badge/platform-Android%20TV-3DDC84?logo=android&logoColor=white)

![Min SDK](https://img.shields.io/badge/minSDK-23-blue)

![Language](https://img.shields.io/badge/language-Kotlin-7F52FF?logo=kotlin&logoColor=white)

![Tested on](https://img.shields.io/badge/tested%20on-Zidoo%20Z9X-1D4ED8)



</div>



---



Nuvio Zidoo Relay is an Android TV app for **Zidoo** devices. NuvioTV can send video files to an external player, which normally means a generic app chooser. This app receives the file, opens it in the Zidoo player, and shows skip buttons using timestamps from [IntroDB](https://introdb.app/) and [Anime Skip](https://animeskip.com/).



It works with video files hosted on debrid services such as Torbox or Real-Debrid and streamed over HTTP or HTTPS. Supported formats include `.MKV`, `.MP4`, and others the Zidoo player can play over HTTP and HTTPS. It does not handle live streams.



## ✨ Features

| Setting | Options | What it does |
|---|---|---|
| **What to skip** | Intro only, Credits only, Intro + Credits | Chooses which segments show a button |
| **Auto-skip** | Off, Intros & recaps, Everything | Skips automatically when the countdown ends. Credits only skip on Everything. |
| **Button countdown** | Seconds | How long the button stays before it hides or auto-skips |
| **Show button early** | Off, 3s, 5s, 10s early | Shows the button before the segment starts. Not used while Auto-skip is on. |
| **Bring button back on seek** | On / Off | Shows the button again if you rewind or fast-forward into a skippable segment |
| **Animation** | Off, Fade, Slide | How the button enters and leaves |
| **Button size** | Small, Medium, Large | Size of the skip button |
| **Button color** | Light, Dark | Light or dark pill |
| **Backup video player** | On / Off | Asks to open another app if the Zidoo player is missing |
| **Subtitle downloader fix** | On / Off (experimental) | Fixes wrong subtitle results for some TV episodes in Zidoo's subtitle downloader |

Also included:

- **Test button** to preview the skip button with your current settings
- **History** of the last 10 relayed videos, with a Check All URLs tool that reports redirects and HTTP status codes
- **Diagnostics** page on your local network, showing recent playback polls and the relay log
- **Crash log** saved to a file, for devices without ADB access


## ⬇️ Download

**[Download the latest APK](https://github.com/timmyp53/NuvioZidooRelay/releases/latest/download/NuvioZidooRelay.apk)** (v0.3.0)

Install instructions and all releases: [download page](https://timmyp53.github.io/NuvioZidooRelay/download.html) · [releases](https://github.com/timmyp53/NuvioZidooRelay/releases)

## 📋 Requirements



- Zidoo device with the Zidoo player installed (`com.zidoo.player`)

- NuvioTV, set to use an external player, with **Send intro and outro timestamps** turned on

- Android 6.0 or newer



## 📺 Installing



1. Install the app and open **Nuvio Zidoo Relay** from your TV's app list.

2. Select **Allow Display Over Video** and turn on the permission.

3. In NuvioTV, open Playback settings and turn on **Send intro and outro timestamps**.

4. Play a video in NuvioTV, choose **Nuvio Zidoo Relay**, and select **Always**.



If NuvioTV keeps showing the "Open with" prompt, clear the default app under **Android Settings → Apps** for NuvioTV or the player it opened.



## 🛠 Building from source



You need Android Studio, or JDK 17 with Android SDK 34.



1. Open the project folder in Android Studio and wait for Gradle sync to finish.

2. Choose **Build → Generate App Bundles or APKs → Generate APKs**.

3. The APK is written to `app/build/outputs/apk/debug/`.



> Release builds are currently signed with the debug key, so they're for sideloading only.



## 🗂 Project structure



| File | Purpose |

|---|---|

| `RelayActivity.kt` | Receives the video from NuvioTV and launches the Zidoo player |

| `SetupActivity.kt` | Settings screen, history, and diagnostics |

| `SkipSessionService.kt` | Tracks playback and shows skip buttons |

| `ZidooContract.kt` | Talks to Zidoo's local control API on `127.0.0.1:9529` |

| `CrashLog.kt` | Saves crash reports to a file |



## Disclaimer



This project is not affiliated with NuvioTV, Zidoo, IntroDB, or Anime Skip.



## License



Copyright 2026 timmyp53. Released under the [MIT License](LICENSE). You're free to use, copy, modify, and fork this project.




