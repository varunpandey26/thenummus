# thenummus — Tech Decisions

> Companion to [IDEA.md](IDEA.md). Status: approved (2026-12-07).

## Platform
- **Android only.** Native app in **Kotlin** with **Jetpack Compose** (Material 3).
- Supports Android 8.0 (API 26) and up; built against the latest Android version.

## App structure
One app module, with code grouped into three layers:

| Layer | What it holds |
|---|---|
| `domain` | Plain Kotlin with no Android code: the money rules (cycle, pool, remaining %, reset, savings/debt, fixed deductions, card bill handling). Fully unit-tested. |
| `data` | JSON file storage, Google Drive sync, Gemini client, encrypted key storage. |
| `ui` | Compose screens and ViewModels (MVVM), with screen navigation. |

- Dependency injection: **Hilt**.
- Async work: **Kotlin Coroutines + Flow**.

## Data storage
- **JSON files are the database** (decided in the idea phase), read and written with **kotlinx.serialization**.
- Files:
  - `profile.json`: salary day and amount, categories, payment methods, fixed deductions
  - `ledger-<year>.json`: all entries for that year
  - `balances.json`: the current cycle (with the fixed deductions already applied in it), Savings and Debt totals, past cycle results, transfers between them
  - `secrets.json`: the Gemini API key (comes with the Gemini feature)
- Ledger files are always written before `balances.json`. If the app is killed in between, deductions that were already written aren't added a second time.
- A data file from a newer app version (higher `schemaVersion`) is refused rather than misread. Unknown fields are ignored.
- Files live in the app's private storage (`files/data/`). Code: `data/json/` for file formats, `data/FinanceRepository` for reads and writes.
- Every file carries a `schemaVersion` so its format can change in later versions, plus `updatedAt` for sync.
- The app loads all files into memory at launch. Each save writes a temporary file first, then swaps it in, so a crash mid-save can't corrupt the data.
- **Money is stored as whole paise (`Long`)**, never as floating-point numbers.

## Sign-in & backup
- **Sign in with Google** through Android's Credential Manager.
- Drive access is requested through Google's authorization API, with only the **`drive.appdata`** permission: a hidden app folder that doesn't clutter the user's Drive.
- Calls go to the **Drive REST API v3** over a plain HTTP client.
- Sync rules:
  - Every local change is uploaded to Drive. Failed uploads are retried when the phone is back online.
  - On app launch, files on Drive that are newer than the local copies are downloaded.
  - If both copies have changed, the newer `updatedAt` wins (per IDEA.md §10).
- Before publishing: check what Google's verification requires for this permission.

## Scheduled jobs
**WorkManager** runs:
- Cycle reset on salary day (it also runs on every app launch, in case a scheduled run was missed)
- Fixed deductions on their day
- Daily reminder notification to log spends
- Daily AI summary
- Sync retries

## AI (Gemini)
- Calls the Gemini API directly with the user's own key. The model is a Flash-tier one suitable for the free tier. Model names change often, so the app doesn't hard-code one: when the key is saved it lists the models that key can use and picks `gemini-flash-latest` if offered, otherwise the newest plain Flash model (no Lite, image or preview variants), and stores that choice. Saving the key again picks afresh.
- One request per day: the previous day's entries and the cycle totals go in, and a short summary comes back. A day with nothing logged gets a line from the app itself, without calling Gemini. The summary is cached on the phone only (`summary.json`, not synced).
- The key is **synced to Drive** in its own file, `secrets.json`, so a new phone picks it up after sign-in.
  - On the phone it is stored encrypted (Android Keystore).
  - On Drive it sits in the hidden app folder, which only this app can open, and only with the user's Google account.
  - Trade-off, accepted: anyone with access to the user's Google account could get to the key.
- With no key set, AI features are hidden.

## Other features
- **App lock:** Android's BiometricPrompt, with the phone's own PIN or pattern as fallback. The app never stores a PIN itself.
- **Charts:** a Compose charting library (e.g. Vico).
- **Export:** CSV, plus a PDF summary using Android's built-in PDF support. The user picks where to save through the system file picker.
- **Notifications:** daily reminder and fixed-deduction alerts.

## Testing
- Unit tests for every money rule in `domain`, especially cycle reset, overspend, savings/debt transfers, card bill exclusion and short-month salary days.
- Tests that files written and read back come out identical.

## Identity
- **Package name (application ID):** `com.thenummus.app` (permanent once published on the Play Store).
