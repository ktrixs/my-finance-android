# My Finance (Android)

Local-first personal finance tracker for Rwanda: MTN MoMo, I&M Bank and Binance.
Everything stays on the phone, in an SQLCipher-encrypted database, behind a PIN.

## Modules

| Module | What it is |
|---|---|
| `core:parser` | Pure Kotlin parser engine (one strategy per provider) with JUnit 5 tests. No Android dependency. |
| `core:insights` | Pure Kotlin money logic: categories, loans, budgets, the salary plan, safe to spend, living off savings. |
| `core:pay` | Pure Kotlin rules for paying: MTN's codes, phone and account numbers, fees, who you paid before, and which MoMo message belongs to which payment. |
| `app` | The Android app: Jetpack Compose (Material 3), Hilt, Room on SQLCipher, WorkManager. |

## How data gets in

| Source | How | Code |
|---|---|---|
| MoMo SMS | Notification access: the SMS app's notifications, only from the `M-Money` sender | `app/.../ingest/MomoNotificationListener.kt` |
| MoMo SMS (`sms` build only) | `RECEIVE_SMS` broadcast and a one-off inbox import, `READ_SMS` | `app/src/sms/` |
| I&M alerts | Gmail over IMAP with an app password, every 30 minutes; only mail from `imbank.co.rw` is fetched | `app/.../ingest/imap/` |
| Binance | Its API every 6 hours, with a read-only key (a key that can trade, withdraw or transfer is refused); or typed in by hand | `app/.../ingest/binance/` |

Every source goes through `MessageIngestor`: parse, find or create the wallet, save once (a unique
dedup key per transaction). Alerts from MoMo or I&M in an unknown layout go to a review list.

## Paying from the app

The app doesn't pay. It opens MTN's own `*182#` window at the right place, with as much of the payment filled in as MTN
takes. MTN asks for the rest, shows who gets it and asks for the PIN, all in a window the app can't see into.

| To | Starts with | With more filled in |
|---|---|---|
| An MTN number | `*182*1*1#` | `*182*1*1*NUMBER#` |
| An Airtel number, by eKash | `*182*1*2#` | `*182*1*2*NUMBER#`, then `*182*1*2*NUMBER*AMOUNT#` |
| Your own bank account, by eKash | `*182*1*2#` | `*182*1*2*ACCOUNT#`, then `*182*1*2*ACCOUNT*AMOUNT#` |
| A shop, by MoMoPay | `*182*8*1*CODE#` | `*182*8*1*CODE*AMOUNT#` |

The codes a payment starts with are the ones MTN and Airtel tell people to dial. Those with more in them are what
people pass on and what other apps in Rwanda open (December 2026), and MTN doesn't take them all:
`*182*1*1*NUMBER*AMOUNT#` was refused at once, with an error that names no reason, while MTN's menu took the same
payment. All codes are in `MtnCodes`, so that a changed menu is one place to follow.

The app can't see a refusal, so it doesn't guess (`CodeWay`):

- What the code leaves out is for the person to type. The app copies the number or account to paste, and shows what to
  do before MTN's window covers it: on a page of its own the first time, under the Pay button from then on.
- Once a payment went through, the app offers to fill in one thing more the next time. That stays if MoMo's message
  says that payment went through too, and otherwise the next one goes the way that worked before.
- While a payment waits, "Did MTN refuse it?" opens the surer code for the same payment, and nothing tries the refused
  one again.

What happens with a payment:

1. `PayViewModel` saves it as waiting (`started_payments`), and `PhoneCodeOpener` dials the code. Without the
   permission to make calls, the code opens in the phone's dialer instead.
2. MoMo's own message comes in like any other. `PaymentMatch` ties it to the waiting payment by its kind, its amount,
   the time and what it shows of the payee; with another amount only if it shows the payee beyond doubt, since the
   amount may have been typed in MTN's window. Only that message turns the payment into a transaction, with what it
   says.
3. The transaction gets the category and note chosen beforehand, and the payee is remembered (`payees`), with the
   number that MoMo's messages mask.

## Build flavours

- `notif`: reads MoMo from notifications. No SMS permission, so it can ship on Google Play first.
- `sms`: adds the SMS permissions, for when Play accepts the SMS-permission declaration.

## Build and test

Needs JDK 17+ and an Android SDK with platform `android-37.2` (set `sdk.dir` in `local.properties`).

```
./gradlew :core:parser:test :core:insights:test :core:pay:test :app:testNotifDebugUnitTest   # unit tests
./gradlew :app:assembleNotifDebug                         # app/build/outputs/apk/notif/debug/, to try things out
./gradlew :app:assembleNotifRelease :app:assembleSmsRelease   # app/build/outputs/apk/<flavour>/release/, for phones
```

Only release builds say anything about speed: a debug build starts and scrolls several times slower.

Two extras for the unit tests, off by default:

- `-Pscreenshots` writes every screen, light and dark, to `app/build/screenshots/`.
- `-Pfilm` writes the motion frame by frame to `app/build/film/` (`MotionFilm`), to look at what a still can't show.

Test data lives in `core/parser/src/test/resources/fixtures/`. The I&M fixtures copy the
layout of real alerts (two layouts, checked against 50 alerts from Sep to Dec 2026) with
made-up names, accounts and amounts. `credit_usd_compact.html` is still synthetic: no real
USD alert has been seen yet. Tests never use real names, phone numbers or accounts.

### Baseline profile

`app/src/main/baselineProfiles/baseline-prof.txt` lists the code that runs when the app opens and when its screens
are used. Android compiles it ahead of time instead of while you wait. A rule that no longer matches anything does
no harm, so it only needs recording again after bigger changes:

1. Install a release build made with `-Punshrunk` (R8 changes the names) on an emulator with root, and clear what it
   recorded before: `adb shell pm art clear-app-profiles app.myfinance`.
2. Open the app and go through every screen, then run `adb shell cmd package dump-profiles
   --dump-classes-and-methods app.myfinance`. It writes what ran to `/data/misc/profman/`: pull that as `tour.txt`.
3. `python3 tools/profile_rules.py tour.txt` writes the profile.

## Security notes

- Database key: 32 random bytes, encrypted by an AES key in the Android Keystore, kept in no-backup storage.
- The Gmail app password and the Binance key are stored the same way.
- PIN: PBKDF2-HMAC-SHA256, 120,000 iterations, random salt. The app locks after a minute in the background.
- Backups and device-to-device transfer are off (`allowBackup=false`, `data_extraction_rules.xml`).
- The app never asks for the MoMo PIN. It uses no accessibility service and doesn't read MTN's window.
- A payment only starts with a tap on Pay. What other apps can send (the shortcuts' intents) opens the empty screen.
