<div align="center">
<img width="1200" height="475" alt="GHBanner" src="https://github.com/user-attachments/assets/0aa67016-6eaf-458a-adb2-6e31a0763ed6" />
</div>

# Run and deploy your AI Studio app

This contains everything you need to run your app locally.

## BalotasPa

This copy requires its own Firebase project. Copy `.env.example` to `.env.local`
and set all `VITE_FIREBASE_*` values from that project's web app configuration.
The app stops at startup when those values are missing. Do not reuse the original
project's configuration if the customer must have separate data.

Set `VITE_ADMIN_LOGIN_EMAIL` to the Firebase Authentication email for `admin01`.
This value is included in the web application and must not be treated as a secret.
Other users sign in with their username; their existing `@lottopro.system`
addresses remain internal Firebase Authentication identifiers. The administrator
must have an Authentication account and a corresponding Firestore `users/{uid}`
profile provisioned separately. The app does not create administrator profiles
or assign a default PIN automatically.

The native APK connects directly to this project's real Firebase Authentication
and Firestore services. Firebase Hosting is reserved for the in-app update
manifest (see below); the current release manifest is published there. The debug
package suffix `.nativepreview` distinguishes the installation, not the database.

There are two native profiles: Admin (stored as `CEO`) and Vendedor (stored as
`VENDEDOR`). Active sellers can read their own profile, tickets and archives;
they can sell and edit/delete their own open, current-day, single-draw tickets.
They can update only their own name and PIN, not their role or commission.
Draws, results and operational prices are readable for selling and calculating
their prizes, but only Admin can change them. In Reportes, expand a draw and
select Excedentes to see or share excess by text, image or PDF. Sellers only
count their own sales. Their individual threshold takes precedence over the
draw default; without either, the tab stays visible but there is no excess.
The default is read with the draw, without any extra seller queries. The first
Admin session on 0.3.1 migrates existing defaults; sales baselines remain in
the Admin-only `drawAdminSettings` collection.
The account profile is verified with the server at login, and role/account
changes clear previously loaded data.

When a draw closes (closing time reached, results entered or draw deactivated),
nobody, Admin included, can register, edit or delete its sales. The confirmation
button shows "SORTEO CERRADO", the app rejects the write, and the Firestore rules
reject it on the server. After the close Admin can only save prizes (when results
are saved or removed) and commission recalculations; those writes cannot change
the total, draw, play count or subtotal, customer, seller, time or sequence.

Sale limits (native APK only; the web app does not enforce them) are measured in
chance pieces per draw and business day; 0 or empty means no limit. Admin sets
them in Configuración › Límites: "Por vendedor" is each user's default quota
(Admin included) and "General" caps the sum of everyone's sales. A per-user
limit in Configuración › Usuarios replaces the default (empty = use default,
0 = unlimited). Exceeding a limit rejects the play and shows what remains;
reducing or keeping a sale is never blocked. Per-seller limits are checked with
the tickets already loaded in the app (no extra reads). The general limit uses
`saleCounters/{drawId}_{businessDate}` only while it is active: each sale that
adds pieces runs a transaction (about one extra read and one extra write) and
needs a connection. Saving the limits rebuilds today's counters from Admin's
loaded tickets, and resetting sales deletes them. Enforcement is client-side.
The `saleCounters` rule is deployed; every device must run a build with sale
limits, because older APKs do not update the shared counter.

Configure the administrator's PIN before using actions that require it.
Changes to Firestore rules are backend permission updates, not website
deployments. Target `balotaspa-5061a` explicitly; do not deploy Functions or the
root Hosting configuration as part of an access update.

Run `npm run test:rules` with Firebase CLI and Java installed. It uses only the
local Firestore emulator and the `demo-balotaspa-access` project; it never writes
test fixtures to the real database. The APK itself does not use that emulator.
`firestore.indexes.json` also contains the previously planned retention field
overrides. Publish only its `indexes` for an access update; TTL/retention requires
separate authorization.

The access rules are deployed to `balotaspa-5061a` and verified against the tested
local rules, including the closed-draw lock for both roles and the
`saleCounters` rule for sale limits. All nine required
composite indexes are ready. TTL remains disabled; these updates did not deploy
Functions or delete application data.

The independent-seller role and list workflow are no longer supported. Existing
records are not deleted or converted; accounts with that role cannot sign in.

The Kotlin project is in `android-native`; its Firebase files are
`android-native/app/google-services.json` and
`android-native/app/src/debug/google-services.json`. Neither file should be
committed. The older Capacitor/web project remains a reference and is not
published by the native APK build.

### In-app updates (release APK)

The release build (`com.byrios.balotaspa`) checks
`https://balotaspa-5061a.web.app/android/version.json` when it opens or resumes
(at most every 15 minutes; no Firestore reads). If a newer `versionCode` exists
it shows an update prompt, downloads the APK, verifies its size, SHA-256,
package and version, and opens the Android installer; the user confirms and must
allow "install unknown apps" for BalotasPa once. Updates are mandatory by
default (`minVersionCode`). Debug builds (`.nativepreview`) never check.

Android only installs an update signed with the same key. The release keystore
lives outside the repository in `C:\Users\georg\BalotasPa-firma` and is referenced
by the ignored `android-native/keystore.properties` (a copy is kept in that
folder). Back up that folder; if it is lost, installed phones cannot receive
updates and every device must uninstall and reinstall manually.

To publish a version, increment `versionCode`/`versionName` in
`android-native/app/build.gradle.kts`, push that commit to `main`, and from
`android-native` run `.\publish-update.ps1 -Notes "What changed" -Deploy`
(add `-Optional` to keep older versions usable). The script builds the signed
release, validates its signature/package/version, uploads the APK to the public
GitHub Release `v<versionName>`, deploys only `version.json` to Firebase Hosting,
and verifies the APK SHA-256 and manifest. Firebase Hosting on Spark does not
allow APK binaries. Keep `balotaspa-byte/balotaspa` public so phones can download
the release without signing in. The release tag must point at the commit with
the matching version; run `gh auth login` first if GitHub CLI is not authenticated.

The first release must be installed manually once; after that, installed release
builds check the existing manifest URL and offer the update. The user confirms
the Android installer, and may need to allow "install unknown apps" for
BalotasPa. The old `.nativepreview` debug build is a separate app.

The first release must be installed manually once; uninstall the old
`.nativepreview` build, which is a separate app.

## Run Locally

**Prerequisites:**  Node.js


1. Install dependencies:
   `npm install`
2. Set the `GEMINI_API_KEY` in [.env.local](.env.local) to your Gemini API key
3. Run the app:
   `npm run dev`
