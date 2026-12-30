# UstreamUsRadio Listener Mobile
Version 2.0.2. Native Android and iPhone/iPad listener shells. Public station content and app screens come from https://ustreamusradio.live/listen-app/; the original bottom player UI is retained and native audio is controlled through a restricted bridge. No studio credentials or administration features are included.

## Builds
Android: Gradle 8.9, JDK 17, Android SDK 35. Run `gradle :app:assembleRelease` in android. Release requires signing with the owner's existing or newly generated private key. Never commit signing keys. The workflow supplies an unsigned release for private signing and an iOS simulator bundle.

iOS/iPadOS: open ios/UstreamUsRadio.xcodeproj in Xcode. Select the owner’s Apple Developer team and appropriate signing provisioning; archive for a physical device distribution destination. Simulator output cannot be installed on a real iPhone or iPad. Public IPA self-hosting on iOS requires an Apple-authorized distribution path. The installable web app remains the public iOS alternative.

## Acceptance
Verify real-device install, navigation, day/night preference, stream start/stop, network interruptions, lock-screen/background audio, headset disconnect and phone calls. Native playback uses the site's HTTPS current-stream metadata route. No audio is bundled.
