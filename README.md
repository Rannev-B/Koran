# AYAH — Quran, one ayah at a time

A native Android app built with Kotlin + Jetpack Compose. Swiss-inspired editorial UI, Arabic Quran text, multilingual interface (English / Русский / العربية), sequential or random reading, saved ayahs, scheduled reminders, and Google Play subscriptions.

## Current implementation
- Native Android project, package: `com.rannev.ayah`
- Quran Uthmani text and translations loaded from AlQuran Cloud (English: `en.sahih`, Russian: `ru.kuliev`).
- Language selection: English, Russian, Arabic (RTL layout).
- Sequential reading progress and random ayah mode.
- Saved ayahs and local notes.
- WorkManager daily / hourly reminders.
- Google Play Billing subscription flow for product ID `ayah_plus_monthly` (monthly subscription; price is configured in Play Console, suggested $2.99).
- Debug APK + release AAB CI artifacts from GitHub Actions.

## Build
Requires JDK 17 and Android SDK 36. The CI workflow provisions Gradle 8.13.

```bash
gradle assembleDebug
gradle bundleRelease
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`  
Release bundle: `app/build/outputs/bundle/release/app-release.aab`

## Google Play setup (required before production billing)
1. Create the app in Play Console using package name `com.rannev.ayah`.
2. Create an auto-renewing subscription product with ID `ayah_plus_monthly`, monthly billing period, and localized pricing (for example $2.99/month).
3. Upload an AAB to an internal testing track and add tester accounts. Billing products are not purchasable until configured and available to testers.
4. Configure a persistent upload key and Play App Signing. Never commit a keystore or passwords.
5. For a production launch, add a trusted server endpoint that verifies each purchase token with the Google Play Developer API and returns entitlements. Client-side Billing is integrated, but client-only entitlement checks are not sufficient fraud protection for a public paid release.
6. Complete the Play Console app-content declarations, Data safety form, privacy policy, store listing, screenshots, and testing requirements.

## CI artifacts
Every push to `main` and every pull request runs Android builds. GitHub Actions uploads a debug APK and an AAB as workflow artifacts. The AAB produced without the signing secrets is unsigned and is not ready for Play upload. The debug APK is intended for device testing only.

To sign a production AAB in CI, add these repository Actions secrets:
- `ANDROID_KEYSTORE_BASE64` — base64-encoded upload keystore
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Do not share signing credentials in chat or commit them to this repository.

## Text, translation and attribution
Quran data is requested from AlQuran Cloud at runtime. Review the selected translation editions, their licensing/attribution requirements, and text rendering carefully before publishing. The app is a reading companion, not a religious authority.

## Reminders
Notifications use WorkManager and require Android 13+ notification permission. WorkManager provides inexact periodic work; exact-to-the-minute alarm delivery is not promised.

## Publishing
Google Play's current target API policy requires new apps to target API 36 or newer as of August 31, 2026. This project targets API 36. Play-distributed digital subscriptions must use Google Play Billing unless an explicit policy exception applies.
