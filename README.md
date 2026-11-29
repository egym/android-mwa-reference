# 📱 Android Ionic MWA Example

This project contains an example of integrating an **Ionic Micro Web App (MWA)** into an Android application.

> The app opens its MWAs with the EGYM MWA SDK (section 6). The SDK is private: npm installs it from EGYM's registry on JFrog, so a build needs a JFrog token (section 0, step 4).

## 🔑 What’s included

### 0. Build from a fresh clone
1. Install Node 22 or newer. The NFC plugin needs it.
2. Use JDK 21. The JDK inside Android Studio works. On macOS: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.
3. Tell Gradle where the Android SDK is: set `sdk.dir` in `local.properties`, or set `ANDROID_HOME`. Android Studio writes `local.properties` when it opens the project.
4. Set `EGYM_NPM_TOKEN` in the shell to a JFrog token that can read the `@egym-private` packages. EGYM gives partners a read-only token; an EGYM developer uses their own JFrog token. `.npmrc` reads the variable, so never write the token into a file in the repo.
5. In the root folder, run `npm ci`. An `E401` or `E404` error for an `@egym-private` package means that `EGYM_NPM_TOKEN` is missing or not valid.
6. Run `./gradlew assembleDebug`, or Run in Android Studio.

Run `npm ci` again after any change to `package.json` or `package-lock.json`. Gradle builds the plugin code inside `node_modules`.

The EGYM package opens each MWA full screen (`MainActivity.kt`). Before each open it syncs the MWA's live update, as the BMA apps do, so the first open on a fresh install shows no error page: a loading view shows until the newest build is on the device. The sync waits at most 30 seconds. After that, or when the sync fails, the package opens a build downloaded earlier or a build preloaded into the assets, and with none it shows "Try again" and "Close".

### 1. Preload an MWA build (optional)
The `build.gradle` (app module) has Gradle tasks that **download and unzip the MWA build from Appflow** into the `assets` directory. They run only when you give an Appflow token:
1. Install the [Appflow CLI](https://ionic.io/docs/appflow/cli).
2. Run `./gradlew assembleDebug -PionicToken=<token>` or `IONIC_TOKEN=<token> ./gradlew assembleDebug`.

Never write the token into a file in the repo. Prefer `IONIC_TOKEN` set from a secret store, because a typed `-PionicToken` stays in the shell history. Do not run the preload with `--info`, because it logs the command line. To drop a preloaded bundle, run `./gradlew cleanMwaAssets`.

### 2. Open an MWA
Each button in `MainActivity.kt` calls `EgymMwa.open` with the app id, the live update channel, the starting route, the initial context and `startDir`, the assets folder `<appId>-<channel>` that section 1 can fill. The package shows the MWA full screen and closes it on `dismiss` or Android back. The close callback gets the reason.

### 3. Messages from the MWAs
The package relays every message that an MWA it opened sends on the topic `subscription` to the shared Portals channel, except `dismiss`, which closes its screen. `HostMessages.kt` listens there, logs each message type with the tag `HostMessages`, and answers `authToken` for the BMA login (section 5). The app has no `dismiss` handler.

### 4. Capacitor plugins
The package screen registers the package's own plugin list. A Capacitor plugin that the MWAs need goes into the package, not into this app.

### 5. Log in as a BMA user (optional, for EGYM testing)
By default the MWAs get the sample context from `MainActivity.kt` and run without a logged-in member. For EGYM testing, the app can first log in as a BMA (Galaxy) user and then open Workouts and NFC as that user, the way the BMA apps do:
1. Copy `bma-login.properties.example` to `bma-login.properties` in the root folder. Git ignores this file.
2. Fill in its three keys with the values of an EGYM test environment: `galaxyUrl` (the Galaxy host of the brand), `mwaApiUrl` (the mwa-api host that the MWAs call) and `liveUpdateChannel` (the Appflow channel for Workouts and NFC).
3. Build and run the app. It starts with "Log in as a BMA user".

After the login, Workouts and NFC open on that channel with `clientId` `egym`, the MWA token as `authToken`, the mwa-api host as `url`, and the user's home gym and email. Bioage keeps the sample context and the channel `reference`. When an MWA asks for a new token (type `authToken` on the topic `subscription`), `HostMessages.kt` gets one from Galaxy and publishes it on the topic `authToken`, and the package passes it on to the MWA. When Galaxy no longer accepts the session, the app starts over at the login.

The password goes only to Galaxy and is never stored or logged. The token stays in memory, so a new app process starts at the login again. Never commit the file, a user, a password or a host name. To build without the login, delete the file.

With an RMWA profile picked (section 7), Workouts and Bioage open as that profile's member instead. NFC keeps the BMA login.

### 6. The EGYM MWA SDK
The package `@egym-private/mwa-sdk`, the EGYM MWA SDK, brings Capacitor 8, Ionic Portals 0.13, Live Updates 0.5, nine Capacitor plugins (Preferences, App, Haptics, Keyboard, Status Bar, Browser, Device, community SQLite and the EGYM NFC wallet plugin) and the navigation plugin `@egym-private/capacitor-mwa-navigation`. Its open call `EgymMwa.open` shows an MWA full screen with one shared live update loader. The plugin `EgymMwaNavigation` lets an MWA open another MWA full screen (today only NFC, `dcbe378a`). The package closes both on `dismiss`, so the host writes no live update or `dismiss` code.

What this app does for it:
- `.npmrc`: the JFrog address of the `@egym-private` packages and the token variable `EGYM_NPM_TOKEN`. It holds no token.
- `package.json`: the two packages and `@capacitor/android`, nothing else.
- `settings.gradle`: includes the Gradle modules of the two packages and the SQLite and NFC modules from `node_modules`.
- `app/build.gradle`: one line, `implementation project(':egym-mwa-sdk')`.
- `MainActivity.kt`: each MWA opens with `EgymMwa.open`. The package screen pads the system bars and brings the plugin list, the Portal config and the loading and error views.

Lines the package cannot take over:
- The `include` and `projectDir` lines in `settings.gradle`. Only the app's settings can add Gradle projects, and the navigation plugin, SQLite and the NFC plugin reach Android only as Gradle modules in `node_modules`.
- `@capacitor/android` and the `:capacitor-android` project, because the SQLite module depends on `project(':capacitor-android')`.

The EGYM NFC wallet plugin comes with the package, so `package.json` does not list it. The NFC MWA calls it as `CapacitorNFCPassWallet`: on its home screen it asks `isWalletAvailable` and shows "Add to Google Wallet" only when the answer is true. When that button shows, the plugin works in this app.

The package's Status Bar plugin turns on the MWAs' own safe area padding (40px at the top, 20px at the bottom), and the package screen sets the CSS safe areas to 0, because it pads natively. MWA builds made before the safe area fix of BMACG-582 use fixed values, so they show the padding twice. The Workouts and NFC builds on the channel `reference` are such builds.

Try the plugin without a login: open Workouts, connect Chrome DevTools to its WebView (`chrome://inspect`) and run `Capacitor.Plugins.EgymMwaNavigation.open({ appId: 'dcbe378a', channel: 'reference', startingRoute: '/nfc/home', initialContext: { ...JSON.parse(AndroidInitialContext.initialContext()).value, startingRoute: '/nfc/home' } })`. NFC opens full screen; its back arrow resolves the call with `closedBy: 'dismiss'`, Android back with `closedBy: 'back'`.

Or tap "Open Reference MWA". It opens the web reference MWA (`9d727e58`, channel `develop`) with the sample context. Its page "Test MWA Navigation" opens NFC through the plugin with one tap (egym/mwa-reference#45; until that is deployed to `develop`, the page is not there).

### 7. RMWA mode: open Workouts and Bioage as a partner member (optional, for EGYM testing)
By default Workouts and Bioage open with the sample context. In the RMWA mode they open as a member of a partner brand that signs its members in with a `memberId` token, on the test environment ext-1 or on production. The member's data comes from a local profile file. Git ignores it.

1. Get the ext-1 signing key once. In egym/mwa-api, run `./scripts/setup-member-id-test-key.sh`. It saves the key as `~/.egym/member-id-jwt/egym-member-id-ext-1.key`. Leave it there: never copy the key into this repo.
2. Write a profile:
   ```bash
   scripts/rmwa-profile.sh --profile ext-1-rmwabrand --client-id rmwabrand --gym-location 999 \
     --member-id <member id> --email <member email> --channel rmwadevelop
   ```
   The script signs a short-lived token for the member and writes `app/src/debug/assets/rmwa-profiles/ext-1-rmwabrand.rmwa-profile.json`. Without `--channel`, the MWAs load the channel `reference`.
3. Build and run a debug build. Only debug builds read this folder, so a release build never carries a token.
4. On the start screen, pick the profile under "Profile for Workouts and Bioage". The line below shows the brand, the environment, the channel and when the token expires. Then tap Workouts or Bioage.

With a profile picked, Workouts and Bioage open on the profile's channel with `clientId`, `gymLocation`, `email` and `memberId` (the token) from the file, plus `url` (the mwa-api host of the profile's environment: `https://mwa-api.ext-1.test.co.egym.coffee` for ext-1, `https://mwa-api.int.api.egym.com` for production), `language` `en-US` and `measurementSystem` `METRIC`. NFC and the Reference MWA keep their usual context. "Sample context" works as before, the BMA login (section 5) included.

Tokens expire after 1 hour. `--ttl 30m` or `--ttl 8h` sets another time, at most `24h`. The app does not open an MWA with an expired token: run `scripts/rmwa-profile.sh --refresh`, which signs a new token for every profile file with the key of its environment, then build and run again. The app also refuses a file that does not follow the format, for example one with an unknown field or an environment other than `ext-1` or `production`, and shows why. It never opens the MWA as someone else instead.

Never commit a profile file, a token, a member ID, a location ID, a member's email or a key. Git ignores `*.rmwa-profile.json` and the profile folder. The iOS and React Native reference apps use the same file format and script.

To load an MWA from your local dev server instead of a channel, use the Ionic Portals dev mode with a debug build. The package names the Portal of each MWA it opens `egym-mwa-host-<appId>`, for example `egym-mwa-host-851e0894` for Workouts:
```bash
portals serve android --application app/build/outputs/apk/debug/app-debug.apk \
  --dev-server http://10.0.2.2:<port> --portal-name egym-mwa-host-851e0894
```
Then tap the MWA's button. It opens with the picked profile, as before. Debug builds allow plain http only to `10.0.2.2`, `localhost` and `127.0.0.1` (`app/src/debug/res/xml/debug_network_security_config.xml`), so the dev server can run without https.

#### Production profiles
Production profiles reach real production services. The start screen marks them with "Production".

1. Get the production signing key once. In egym/mwa-api, run `./scripts/setup-member-id-test-key.sh --production`. It saves the key as `~/.egym/member-id-jwt/egym-member-id-prod.key`. Leave it there.
2. Find the test members in egym/mwa-api (private), in `deployment/helm-chart/values-prod-co-prod.yaml` under `general.vars.passwordlessJwt.egymKey.members`. Each entry gives one profile: its `issuer` is the client id, its `partnerLocationId` the gym location and its `memberId` the member ID.
3. Write the profile. Production needs `--channel`: the partner's production channel, `<client id>production`. Use a placeholder email.
   ```bash
   scripts/rmwa-profile.sh --environment production --profile prod-<client id> --client-id <client id> \
     --gym-location <partner location id> --member-id <member id> --email <placeholder email> \
     --channel <client id>production
   ```
   The script prints a warning that the profile reaches production.
4. Build, run and pick the profile, as for ext-1.

These test accounts link without the emailed code: no code is sent, and any code is accepted. Production accepts the key only after egym/mwa-api#980 is merged and released. Until then, a production profile opens the MWA but its sign-in fails.

---

## ✅ Summary
This project demonstrates the **full integration cycle of MWA**:  
**preloading the bundle → rendering it on screen → handling event communication between Android and Ionic.**
