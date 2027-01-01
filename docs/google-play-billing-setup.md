# Google Play Billing setup for AYAH

This guide is for the adult who owns the Play Console developer account and is responsible for payments, identity, tax and legal agreements. A Play Console developer must be at least 18 years old. A parent or guardian must own and operate that account for a minor developer; do not try to bypass the age or identity checks.

## 1. One-time cost and the ongoing fee

- Google Play Console full-distribution developer registration: **US$25 once**, not an annual subscription.
- Google Play also takes a service fee from paid digital transactions. The rate depends on region, install cohort and programme. Under the currently rolled-out EEA structure, auto-renewing subscriptions using Play Billing are listed as 10% service fee plus a 5% billing fee (15% combined). Other markets may still use the standard 15% subscription rate until their rollout. Check the fee page for the account's exact market.
- Example only: $2.99 × 0.85 ≈ $2.54 before applicable tax, refunds, exchange-rate effects or other adjustments. The developer's payout is not simply the sticker price.

Official pages:
- Play Console registration and age requirement: https://support.google.com/googleplay/android-developer/answer/6112435
- Service fees: https://support.google.com/googleplay/android-developer/answer/112622

## 2. Create the Play Console app

1. The adult account owner opens Play Console and completes registration, identity verification and the developer agreement.
2. Create an app named AYAH. Choose the default language and app/game category.
3. The Android package name is fixed in this project as `com.rannev.ayah`. Do not change it after the Play Console app is created.
4. Complete the developer profile, contact details, payments profile and any required verification.
5. For a personal developer account, follow the testing and device-verification tasks shown by Play Console before requesting production access.

## 3. Create the subscription product

In Play Console:

1. Open **Monetize with Play → Products → Subscriptions**.
2. Choose **Create subscription**.
3. Use this exact product ID: `ayah_plus_monthly`. Product IDs are permanent once created.
4. Product name: `AYAH Plus`.
5. Add accurate benefits such as:
   - `Personal notes on ayahs`
   - `Support continued development`
6. Create a base plan named `monthly` with a one-month billing period and automatic renewal.
7. Set the base plan price. A reference price is USD $2.99/month; configure localized prices and tax handling in Play Console. Google Play returns the user's actual localized price to the app.
8. Activate the base plan. Creating only the subscription object without an active base plan does not make it purchasable.
9. Do not describe core Quran reading, translations, bookmarks or the dark theme as paid benefits. They remain free in AYAH.

Google's guide: https://support.google.com/googleplay/android-developer/answer/140504

## 4. How the app's purchase screen works

The code is in `app/src/main/java/com/rannev/ayah/PlayBillingManager.kt`.

- The app connects to Google Play Billing.
- It queries the subscription product and reads the localized price from Google Play.
- The Subscribe button launches the Google Play purchase sheet.
- The app checks purchases on launch and supports Restore purchases.
- The app acknowledges an initial purchased transaction.
- The `isPlus` entitlement unlocks personal notes only. The full Quran and dark theme are never locked.

The purchase sheet will not show the product until the app has been uploaded to a testing track, the product/base plan is active, and the tester is eligible. Install the app from the Play testing link with a tester Google account; a locally sideloaded debug build may not behave like a Play-distributed test build.

## 5. Add license testers and test

1. Open Play Console test settings and add the Google accounts that will test purchases.
2. Upload a signed AAB to an internal testing track.
3. Add testers to the track and share the opt-in link.
4. Install the app from Google Play using the same tester account.
5. Open AYAH Plus. Confirm that Google Play displays the correct localized price and monthly renewal terms.
6. Test a successful purchase, cancellation, pending purchase behaviour, expiry/refund simulation and Restore purchases.
7. Check that the free Quran, translations, bookmarks and dark theme still work without a subscription.

Use test accounts and Play's test payment methods; do not use a real payment card for routine QA.

## 6. Production requirement: verify purchases on a secure backend

The current Kotlin client can launch and query Billing purchases, but it does **not** call a developer-controlled server to verify purchase tokens. Do not ship a commercial subscription with client-only entitlement checks.

For production:

1. Deploy an HTTPS backend endpoint, for example `POST /play/verify`.
2. After BillingClient reports a purchase, send the purchase token and product ID to that endpoint. Do not trust a client-supplied boolean such as `isPlus=true`.
3. Give the backend a dedicated Google Cloud service account with the minimum required Play Developer API access. Keep its credentials on the server only, never in the APK or GitHub source.
4. The backend calls the Google Play Developer API's subscription purchase endpoint (currently `purchases.subscriptionsv2.get`) and checks the package name, product, purchase state and expiry/renewal state.
5. Store processed purchase tokens server-side and prevent replay/duplicate entitlement grants. Grant Plus only when Google confirms a completed purchase.
6. Acknowledge the purchase only after it has been verified and the entitlement is granted. This app currently acknowledges in the client; move acknowledgement to the trusted backend as part of the production change.
7. Configure Real-time Developer Notifications (RTDN) through Google Cloud Pub/Sub to receive renewal, cancellation, grace-period, hold and expiry events. Re-check the subscription with the Developer API when an event arrives.
8. Make the app read the entitlement from your backend. Keep private notes local unless you explicitly add account-based note sync and disclose that in the privacy policy.

Official security guidance: https://developer.android.com/google/play/billing/security  
Billing integration: https://developer.android.com/google/play/billing/integrate

## 7. Signing and release

1. Generate an upload keystore and store a secure backup with the adult account owner.
2. Add the four GitHub Actions secrets documented in the repository README. Use GitHub's Secrets UI; never paste credentials into chat or source code.
3. Confirm the CI run creates a signed release AAB.
4. Enable Play App Signing in Play Console and upload the AAB to internal testing.
5. Keep the upload keystore safe. Losing it can delay future updates; do not commit it to the repository.

## 8. App listing and compliance

Before production submission, finish:
- Store listing, screenshots, app icon, short and full descriptions.
- Public privacy policy URL and monitored support contact.
- Data safety form, content rating, target audience and app access declarations.
- Subscription terms, clearly visible localized price, billing period, automatic renewal and cancellation instructions.
- Testing requirements and Play review tasks.

The in-app Manage subscription link opens Google Play's subscriptions page. Verify it works on a real tester device.

## Important status

The repository includes the BillingClient purchase flow and an example subscription UI. It is not yet a production payment service until the product/base plan is active in Play Console and the secure backend verification described above exists. Do not represent an unsigned CI build or the client-only purchase check as ready for public paid release.
