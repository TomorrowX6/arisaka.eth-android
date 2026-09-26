# Arisaka Writer for Android

Native Android writing app for [arisaka.eth](https://github.com/TomorrowX6/arisaka.eth). Built with Jetpack Compose and Material 3. The login screen has one GitHub button and connects to `https://writer.000.moe` automatically.

The backend lives in [arisaka.eth-workers/writer](https://github.com/TomorrowX6/arisaka.eth-workers/tree/main/writer). Sign-in uses the GitHub App web flow with PKCE in a Custom Tab; GitHub's redirect returns to the app through an App Link on `writer.000.moe`. The Worker commits Markdown posts to `TomorrowX6/arisaka.eth` after checking the authorized GitHub account. The app stores GitHub tokens and local drafts using Android Keystore encryption.

The editor works like Notion: a post is a page with a cover, a title and properties (date, tags, category, summary, path, draft status), followed by blocks. Paragraphs, headings, bullet, numbered and to-do lists, quotes, callouts, code, dividers, images and formulas are edited in place; tables, HTML, directives such as `::github{}` and anything else are kept as editable Markdown blocks. Type `/` for the block menu, or Markdown shortcuts (`# `, `- `, `1. `, `[] `, `> `, ```` ``` ````, `---`) at the start of a line. The toolbar above the keyboard formats the selection, turns blocks into other types, indents, moves and deletes them. The whole page can also be edited as Markdown source.

Editing is lossless. The Markdown is parsed with CommonMark and every block keeps its exact source text until it is changed, so saving rewrites only the blocks you touched. Unit tests check that the site's posts come back byte for byte and that rewriting every block renders the same HTML.

Images picked from the gallery are shrunk to 2048 px on the longest edge and re-encoded as WebP (quality 80), which also drops EXIF data such as the location; GIFs are uploaded unchanged. The Worker stores them in Cloudflare R2 and serves them from `https://writer.000.moe/media/`.

Unsaved changes stay in an encrypted local draft and can be discarded. GitHub commits do not publish the Arweave/ENS site; its `Deploy Permaweb` workflow remains manual. The current backend edits top-level `src/content/posts/<slug>.md` files only.

## Build

Open this repository in Android Studio, or run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

On Windows use `gradlew.bat` instead. Install `app/build/outputs/apk/debug/app-debug.apk`, open it, tap **使用 GitHub 登录**, and authorize on GitHub; the app reopens by itself. Download the debug APK from [Releases](https://github.com/TomorrowX6/arisaka.eth-android/releases).

Android SDK 36 and JDK 17 are required for local builds. No GitHub App secret or private key is packaged in the APK; the Worker holds the client secret.

Code is shown in the bundled [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) because some Android skins replace the system monospace font; its SIL Open Font License ships in `app/src/main/assets/licenses/`.

The App Link only verifies for APKs signed with the certificate listed in the Worker's `ANDROID_CERT_SHA256`. Released APKs are signed with the build machine's debug keystore. An APK signed with another key still signs in: the callback page forwards to the `arisaka-writer://` scheme, with PKCE and `state` protecting the code.
