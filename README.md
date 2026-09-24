# Arisaka Writer for Android

Native Android writing app for [arisaka.eth](https://github.com/TomorrowX6/arisaka.eth). Built with Jetpack Compose and Material 3. The login screen has one GitHub button and connects to `https://writer.000.moe` automatically.

The backend lives in [arisaka.eth-workers/writer](https://github.com/TomorrowX6/arisaka.eth-workers/tree/main/writer). It uses GitHub App Device Flow and commits Markdown posts to `TomorrowX6/arisaka.eth` after checking the authorized GitHub account. The app stores GitHub tokens and local drafts using Android Keystore encryption.

The editor supports formatted text, Markdown source, title/date/tags/category, draft status, article lists, and SHA conflict detection. GitHub commits do not publish the Arweave/ENS site; its `Deploy Permaweb` workflow remains manual. The current backend edits top-level `src/content/posts/<slug>.md` files only.

## Build

Open this repository in Android Studio, or run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

On Windows use `gradlew.bat` instead. Install `app/build/outputs/apk/debug/app-debug.apk`, open it, tap **使用 GitHub 登录**, and enter the device code on GitHub. Download the debug APK from [Releases](https://github.com/TomorrowX6/arisaka.eth-android/releases/tag/v0.1.0).

Android SDK 36 and JDK 17 are required for local builds. No GitHub App secret or private key is packaged in the APK.
