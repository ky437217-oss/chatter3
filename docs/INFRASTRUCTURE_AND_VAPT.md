# Chatter Infrastructure, Edge Protection & VAPT Guide

Chatter is a **serverless Android app** (Kotlin + Jetpack Compose) built directly on **Firebase Auth (Google Sign-In)**, **Cloud Firestore**, **Firebase App Check**, and **Firebase AI Logic**. Because there is no custom HTTP backend server inside this repository, protections split cleanly between:

1. **Enforced in this repository (active now)**
2. **Managed by Google Cloud / Firebase (configured in Console, not in Android code)**

---

## 1. What Is Enforced Right Now in This Repo

- **HTTPS-Only Network Security Config** (`app/src/main/res/xml/network_security_config.xml` + `AndroidManifest.xml`): blocks cleartext `http://` traffic globally and trusts system certificate authorities only.
- **Backup Hardening** (`AndroidManifest.xml`, `backup_rules.xml`, `data_extraction_rules.xml`): sets `android:allowBackup="false"` and excludes local `sharedpref`, `database`, and `file` domains from cloud backup and device transfer.
- **Client-Side Rate Limiting & Abuse Guard** (`app/src/main/java/com/example/data/SecurityGuard.kt`): sliding-window throttling wired into `ChatterViewModel` and `ChatterAiViewModel`:
  - Messages: 12 requests / 10 seconds
  - Status posts: 3 requests / 60 seconds
  - Group creation: 3 requests / 60 seconds
  - Profile updates: 5 requests / 30 seconds
  - AI requests (triage, catch-up, smart replies, rewrite, message check, assistant): 8 requests / 60 seconds
- **Input & URI Sanitization**: strips unsafe ASCII control characters and bidi override characters; allows only `https://`, `content://`, and `android.resource://` URI schemes before writing to Firestore.
- **Zero-Trust Firestore Security Rules** (`firestore.rules`):
  - Default-deny catch-all (`allow read, write: if false;`)
  - Auth required on every collection; Google Sign-In only (no anonymous auth)
  - Owner-only `/users/{userId}` and `/users/{userId}/calls/{callId}`
  - Zero-PII `/directory/{userId}` (`visibility == 'public'`)
  - Member-isolated `/conversations/{id}` and `/messages/{id}`
  - Strict field allow-lists (`hasOnly` / `affectedKeys().hasOnly`), size limits, server timestamp ceiling (`<= request.time`)
  - Safe URI scheme validation (`isSafeUrl`) blocking `javascript:`, `http://`, `data:`, `file://`
  - Conversation create enforces `lastMessageSenderId == request.auth.uid`
  - Status viewer updates enforce monotonic self-addition only (`viewedBy`)
- **App Check Client Wiring** (`AppCheckHelper.kt`): debug token in debug builds and reCAPTCHA Enterprise provider in release builds.
- **On-Device Android Protection** (`AndroidProtectionHelper.kt` + `AppLockScreen.kt`):
  - Optional **App Lock (fingerprint / face / PIN / pattern)** via native `KeyguardManager.createConfirmDeviceCredentialIntent` with automatic re-lock on background (`onStop`) and manual **Lock app now** action in Settings.
  - **Screen Privacy (`FLAG_SECURE`)** toggle to block screenshots, screen recording, and Recents previews.
  - **Overlay / Tapjacking defense** (`filterTouchesWhenObscured = true`) on window decor and content root.
  - **Sensitive Clipboard Masking** (`ClipDescription.EXTRA_IS_SENSITIVE`) on Android 13+.
  - **Android Keystore AES-256-GCM health check** (`chatter_integrity_aes_key`) and live **APK signing certificate SHA-256 digest** surfaced in Settings -> Android protection.
  - **Release R8 shrinking & obfuscation** (`isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-rules.pro` stripping `Log.v`/`Log.d`, `res/raw/keep.xml` preserving dynamically looked-up Firebase resource names).

---

## 2. WAF, DDoS, CDN, Load Balancing & Auto-Scaling (Google Cloud / Firebase)

These controls cannot be provisioned inside an Android APK. Here is the real architecture and console setup:

| Layer | Serverless Firebase (Current App) | If Adding a Custom API / Media Backend |
|---|---|---|
| **WAF & Bot Defense** | Enable **Firebase App Check Enforcement** in Firebase Console for **Cloud Firestore** and **Firebase AI Logic** (reCAPTCHA Enterprise / Play Integrity). | Put **Google Cloud Armor** WAF in front of a Global External Application Load Balancer (OWASP Top 10 preconfigured rules + bot management). |
| **DDoS Protection** | Google Cloud provides built-in Layer 3/4/7 absorption for Firebase & Google APIs automatically. | Attach **Cloud Armor Adaptive Protection** + rate-based ban rules (`THROTTLE` / `DENY_429`). |
| **CDN** | Static assets in APK are local; Google-hosted profile images serve over Google CDN. | Serve uploaded media via **Firebase Hosting** or **Cloud Storage + Cloud CDN** with signed URLs and `Cache-Control` headers. |
| **Rate Limiting** | Client `SecurityGuard` + Firebase Auth/AI Logic per-project quotas + Firestore billing alerts/budget caps. | Enforce server-side rate limits in **Cloud Armor** (per IP) and **Cloud Run / Redis** (per UID). |
| **Load Balancer & Auto-Scaling** | **Cloud Firestore** and **Firebase AI Logic** are automatically load-balanced and multi-region auto-scaled by Google. | Deploy custom services to **Cloud Run** behind a **Global External Application Load Balancer** with `min-instances`, `max-instances`, and CPU/concurrency autoscaling. |

### Recommended Production Checklist (Firebase & GCP Console)

1. **Firebase Console -> App Check**: verify Android app attestation (Play Integrity for Play Store release builds, reCAPTCHA Enterprise for debug/sideload release) and switch **Cloud Firestore** & **Firebase AI Logic** from *Monitor* to *Enforce*.
2. **Firebase Console -> Usage & Billing**: set daily budget alerts (e.g., 50% / 80% / 100%) and review Firestore read/write quotas and Gemini token quotas.
3. **Google Cloud Console -> IAM & API Keys**: restrict the Android API key in `google-services.json` to package `com.aistudio.chatter.kqvrmx` and your release + debug SHA-1 fingerprints.
4. **Release Build Hardening (`app/build.gradle.kts`)**: enable R8 minification (`isMinifyEnabled = true`, `isShrinkResources = true`) with Firebase/Moshi/Compose keep rules before Play Store release.
5. **Cloud Armor (only when adding custom HTTP backend)**:
   ```bash
   # Example Cloud Armor policy with rate limiting + OWASP SQLi/XSS rules
   gcloud compute security-policies create chatter-waf-policy
   gcloud compute security-policies rules create 1000 \
     --security-policy=chatter-waf-policy \
     --expression="evaluatePreconfiguredWaf('xss-v33-stable') || evaluatePreconfiguredWaf('sqli-v33-stable')" \
     --action=deny-403
   gcloud compute security-policies rules create 2000 \
     --security-policy=chatter-waf-policy \
     --src-ip-ranges="*" \
     --action=throttle \
     --rate-limit-threshold-count=120 \
     --rate-limit-threshold-interval-sec=60 \
     --conform-action=allow \
     --exceed-action=deny-429 \
     --enforce-on-key=IP
   ```

---

## 3. Running Local Load Testing & VAPT Verification

Run against the **local Firestore emulator only** (`127.0.0.1:8085`). The script refuses any non-local host.

```bash
# Functional & security rules unit tests
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js

# Local VAPT checks + concurrent burst read/write latency benchmark
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node security/load-and-vapt-check.js
```

For full production load testing of any custom HTTP backend you add later, use **k6** or **Locust** against a dedicated staging environment (never unannounced against production).

---

## 4. OWASP MASVS Security Audit Summary

| Area | Status | Notes |
|---|---|---|
| Storage (`MASVS-STORAGE`) | Verified | No plaintext credentials; `allowBackup="false"` and explicit backup/transfer exclusions; no broad storage permissions (uses Photo Picker). |
| Crypto & Network (`MASVS-NETWORK`) | Verified | HTTPS-only via `network_security_config.xml`; system CAs only; no custom trust-all SSL managers. |
| Auth & Access (`MASVS-AUTH`) | Verified | Google Sign-In via Credential Manager (no anonymous auth); zero-trust Firestore rules verified by emulator tests. |
| Input & URI Safety (`MASVS-PLATFORM`) | Verified | `SecurityGuard` + Firestore `isSafeUrl` reject `javascript:`, `http://`, `data:`, `file://`, and bidi/control chars. |
| Resilience & Abuse (`MASVS-RESILIENCE`) | Partial | Client `SecurityGuard`, App Lock, Keystore AES-256 check, signing cert digest, `FLAG_SECURE`, tapjacking guard, R8 release minification, and App Check client wired; **remaining Console steps**: enforce App Check in Firebase Console, restrict API keys by SHA-1, and add Play Integrity / Cloud Armor if scaling a custom backend. |
