# Stack

Land a block. Catch the lean. See how high you can go.

<p>
  <a href="https://play.google.com/store/apps/details?id=com.stackapp.stack"><img src="media/google-play-badge.png" width="208" alt="Get it on Google Play" /></a>
</p>

[Website](https://stack.dayaonweb.dev) · [Google Play](https://play.google.com/store/apps/details?id=com.stackapp.stack)

<p align="center">
  <img src="media/screenshots/play-phone.png" width="230" alt="A 15-layer tower tipping to the right" />
  <img src="media/screenshots/mixed-phone.png" width="230" alt="A wedge above a disc in the mixed trial" />
  <img src="media/screenshots/night-phone.png" width="230" alt="A round in the optional Night theme" />
</p>

## Play

- Tap to drop. Tilt your phone or drag across the board to steady the tower.
- Beat your best in Steady, Wobbly or Chaos. Try four short challenges, including a rolling disc and a recovery drill.
- Share your tower or compare daily scores with friends. Sign-in and reminders are optional.

The game is free. The optional Style Pack pairs three themes with three original soundtracks.
Try a round before buying. Styles leave the physics and scoring unchanged.

## Develop

Requires **JDK 21** and **Android SDK 36**. The app supports Android 8.0 and newer.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug lintDebug
android run --apks app/build/outputs/apk/debug/app-debug.apk --activity com.stackapp.stack.MainActivity --device <serial>
```

Debug builds run with offline services by default. To connect your own Firebase
project, add a private `app/google-services.json` and build with
`-Pstack.firebaseDebug=true`. Enable guest authentication and Google sign-in,
register your signing certificates, and deploy the included database rules.
Keep service configuration, signing keys, and local environment files out of Git.

For a signed release, configure `keystore.properties` using
[the example](keystore.properties.example):

```powershell
.\gradlew.bat testDebugUnitTest lintRelease assembleRelease bundleRelease
```

### Project layout

| Path | Purpose |
| --- | --- |
| `app/src/main` | Gameplay, screens, audio, and service integration |
| `app/src/test` | Physics, camera, timing, and product-rule checks |
| `app/src/androidTest` | Device journeys and audio lifecycle checks |
| `firebase` | Security rules, remote defaults, receipt verification, and privacy page |
| `scripts` | Original asset generation and release checks |
| `media` | Actual app captures and device-frame layouts |

### Verify

Device journeys cover onboarding, rapid taps, falls and replay, backgrounding,
rotation, audio focus, username search, purchase gating, and account/review flows.
Account and purchase journeys use controlled responses and do not create public
test players. A separate QA application can exercise the journeys on a phone
without replacing the installed game or its Google session:

```powershell
$env:ANDROID_SERIAL = "<serial>"
.\gradlew.bat connectedDebugAndroidTest '-Pstack.testApplicationIdSuffix=.qa'
firebase emulators:exec --only firestore --project demo-off-balance "node firebase/tests/rules.test.mjs"
npm --prefix firebase/functions test
python scripts/check_public_source.py
```

Tests verify behavior; emulator results do not establish real-device frame rate,
battery use, or temperature. Check those on physical devices before a store release.

`PhysicalServiceTest` provides opt-in authenticated service checks. Run it against
a configured, signed `liveTest` build with `stack.testBuildType=liveTest` and the runner
arguments `class=com.stackapp.stack.PhysicalServiceTest` and `liveServices=true`.
Sign in first. These checks refresh authentication, require App Check, verify the
closed store response, and reject an invalid receipt without making a purchase.
The live test build keeps the test runtime intact and is never a store artifact.

### Online services

Deploy the security rules and indexes before enabling online competition. Remote
defaults control bundled features, optional offers, review opportunities, and
reminders. Cached settings support offline play; changes activate at safe app
boundaries. Sales stay off unless both payment and verification controls are on.

The purchase service requires an active Google Play product, Android Publisher API
access, App Check, and a supported function deployment plan. The service verifies
and acknowledges receipts; pending payments never unlock content. Restore remains
available for previously owned content when new sales are disabled.

### Contribute

Keep changes focused and include a reproducible case for behavior fixes. Run the
checks relevant to the change, exercise phone and unfolded layouts for UI work,
and include screenshots when the visual result changes. Do not commit private
configuration, credentials, personal data, or local documentation directories.

[Privacy](https://stack-damercy.web.app/privacy) · [Asset credits](app/src/main/assets/ASSET_SOURCES.md) · [Issues](https://github.com/Damercy/Stack/issues)

Google Play and the Google Play logo are trademarks of Google LLC.
