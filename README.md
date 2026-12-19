# Fox Browser

Fox Browser is an Android browser starter project built with Kotlin and Android WebView.

## Included in this first version
- Address/search bar (URLs and Google search)
- Back and forward navigation
- Reload and home controls
- Page loading progress indicator
- Page title display
- Share current page
- Android system back button navigates browser history

## Requirements
- Android Studio (Ladybug or newer recommended)
- JDK 17
- Android SDK Platform 35
- Internet connection

## Open and run
1. Download or clone this repository.
2. Open the `FoxBrowser` folder in Android Studio.
3. Allow Gradle to sync and install requested Android SDK components.
4. Connect an Android phone with USB debugging enabled, or create an emulator.
5. Press **Run**.

## Package details
- Application ID: `com.ollatek.foxbrowser`
- Minimum Android version: Android 6.0 (API 23)
- Version: `1.0.0`

## Important next steps
This is a functional starter, not yet a feature-complete production browser. Before release, add and test:
- Tabs and tab switching
- Bookmarks and browsing history
- Downloads and file chooser support
- Private/incognito mode
- Permission handling and safer browsing controls
- Custom home page and Fox Browser branding/assets
- Privacy policy and security review

WebView uses the Android System WebView provider installed on the device. Keep Android and WebView updated.
