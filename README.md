# My Finance (Android)

Local-first personal finance tracker for Rwanda: MTN MoMo, I&M Bank and Binance.

## Modules

| Module | What it is |
|---|---|
| `core:parser` | Pure Kotlin parser engine (one strategy per provider) with JUnit 5 tests. No Android dependency. |

The Android app module (`app`, Compose + Hilt + Room/SQLCipher) arrives in Phase 2.

## Run the parser tests

```
./gradlew :core:parser:test
```

Test data lives in `core/parser/src/test/resources/fixtures/`. The I&M fixtures copy the
layout of real alerts (two layouts, checked against 50 alerts from Sep to Dec 2026) with
made-up names, accounts and amounts. `credit_usd_compact.html` is still synthetic: no real
USD alert has been seen yet.
