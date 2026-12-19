# My Car — Android WebView project

This package is an updated development source based on `My_Car_Android_Updated.zip`.

## Included in this update
- Existing expenses, quick presets, maintenance calculations and reports retained from the supplied source.
- Added separate Drive, Emergency Contacts, Documents and Security pages.
- GPS speed display using Android location permission (device testing is required).
- Destination hand-off to Google Maps.
- Multiple emergency contacts stored locally with direct call links.
- Local document vault using IndexedDB in the app WebView.
- Local PIN screen-lock action (not biometric authentication and not encryption).
- Black-and-gold styling and the footer phrase `دعوة حلوة لأبي` on every app page.

## Important limitations — not a release-ready APK
- No verified, complete nationwide Egypt speed-camera dataset was supplied. Radar warnings are intentionally not enabled; fabricated camera locations would be unsafe.
- Android biometric authentication has not been integrated.
- The current backup/restore remains the original JSON download/file-picker workflow. A dedicated SAF folder workflow has not been implemented.
- GPS, documents, and external navigation require testing on a real Android device.
- The launcher icon in this package is the existing simple car silhouette, not the requested photorealistic front-facing illuminated car.
- This environment has no Android SDK or Gradle executable, so an APK could not be built or install-tested here.

## Build with GitHub Actions
Upload the contents of this project to a GitHub repository, then run **Build My Car APK** under Actions. The workflow uses Java 21 and Gradle 8.9. A successful run produces the `My-Car-debug-APK` artifact.
