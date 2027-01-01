# AYAH — Quran, one ayah at a time

AYAH is a native Android reading companion with a calm editorial reading surface inspired by modern Bible-reading apps, adapted for the Quran.

## Product scope

- Complete Quran: all 114 surahs and 6,236 ayahs.
- Offline text bundle: Uthmani Arabic, Russian Sablukov translation, English Saheeh International edition.
- Russian, English and Arabic interface; Arabic layout uses RTL.
- Daily ayah card, sequential reading progress, random reading mode, full surah library, verse search, bookmarks and sharing.
- Continuous surah typography: actions are tucked into a three-dot verse menu.
- Optional side-by-side translation comparison in a surah.
- Daily or hourly reminders with a home-screen widget showing the ayah of the day.
- Welcome setup for language, light/dark theme and reminder rhythm.
- Dark theme is free. Quran reading, translations, bookmarks, verse search and reminders are free.
- Optional AYAH Plus monthly subscription supports development and unlocks personal ayah notes only.
- Google Play Billing client integration for subscription product ID `ayah_plus_monthly`.

## Offline Quran data

The following data files are bundled under `app/src/main/assets/quran/`:

- `arabic_uthmani.json` — Uthmani script from the Tanzil snapshot.
- `russian_sablukov.json` — Russian translation by G. S. Sablukov.
- `english_saheeh.json` — Saheeh International English translation distributed through QuranEnc.
- `chapters.json` — chapter names and verse counts.

Read `docs/text-data-attribution.md` before redistributing this application. The Arabic source is to be distributed verbatim; do not edit the text. Translation editions have their own attribution and terms.

## Build locally

Requires JDK 17, Android SDK 36 and Gradle 8.13.

```bash
gradle assembleDebug
gradle bundleRelease
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`  
Release APK: `app/build/outputs/apk/release/app-release.apk`  
Release AAB: `app/build/outputs/bundle/release/app-release.aab`

## Google Play subscription

The current client uses Google Play Billing Library and expects:

- Product ID: `ayah_plus_monthly`
- Product type: subscription
- One-month auto-renewing base plan
- Localized price configured in Play Console (reference price: USD $2.99 / month)
- Entitlement: personal notes attached to ayahs; reading remains free

See `docs/google-play-billing-setup.md` for the setup guide. AYAH checks active purchases using Google Play Billing directly on-device and does not require a separate server or rented backend. This simple client-side check is suitable only for a low-value voluntary support tier: a modified APK can bypass a local entitlement flag.

## CI artifacts and releases

Pushing to `main` starts GitHub Actions. The workflow builds a debug APK, release APK and AAB, and uploads them as workflow artifacts. A successful main-branch build also publishes a GitHub prerelease containing the debug APK.

The debug APK is for device testing only and uses the application ID suffix `.debug`. It is not the package to upload to Google Play. A Play release requires a signed release AAB.

## Release signing

Create and keep an upload keystore on the adult account owner's secure device. Never commit the keystore or passwords. Configure these GitHub Actions repository secrets:

- `ANDROID_KEYSTORE_BASE64` — base64-encoded upload keystore
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Without the signing secrets, the AAB and release APK are unsigned and not suitable for Play upload.

## Privacy and reminders

- Quran text and translations are read from bundled assets. No Quran API calls are made.
- Bookmarks, reading position, app preferences and notes are stored locally on the device.
- Reminder notifications are scheduled locally using WorkManager. Android may defer their exact delivery time to protect battery life.
- Google Play processes subscription payments and purchase metadata.
- Notes are local and are not synced to an account.

See `docs/privacy.html` and `docs/subscription-terms.html`. Replace the contact placeholders and host these documents at stable public URLs before publication.

## Google Play target API

This project targets API 36. Google Play's policy requires API 36 or newer for new apps and app updates submitted from August 31, 2026.
