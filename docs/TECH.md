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
  - `profile.json`: mode (`salary` or `tracking`), salary day and amount, monthly limit, categories, payment methods, fixed deductions, recurring items with their history
  - `ledger-<year>.json`: all entries for that year
  - `balances.json`: the current cycle (with the fixed deductions already applied in it), Savings and Debt totals, past cycle results, transfers between them
  - `secrets.json`: the Gemini API key (comes with the Gemini feature)
- Ledger files are always written before `balances.json`. If the app is killed in between, deductions that were already written aren't added a second time.
- A data file from a newer app version (higher `schemaVersion`) is refused rather than misread. Unknown fields are ignored.
- Files live in the app's private storage (`files/data/`). Code: `data/json/` for file formats, `data/FinanceRepository` for reads and writes.
- Every file carries a `schemaVersion` so its format can change in later versions, plus `updatedAt` for sync.
- The app loads all files into memory at launch. Each save writes a temporary file first, then swaps it in, so a crash mid-save can't corrupt the data.
- **Money is stored as whole paise (`Long`)**, never as floating-point numbers. With another home currency the same field holds hundredths of that currency (cents); yen is shown rounded, and dinars keep 2 of their 3 decimals.
- **Home currency** (IDEA 4.11): `Profile.currency`, an ISO code synced in `profile.json` (missing = `INR`). `FinanceRepository` sets `HomeCurrency.current` whenever data becomes Ready, and `formatMoney()` (formerly `formatRupees`) reads it: rupees in lakh grouping, others through the phone locale's `NumberFormat` with the symbol from `Currencies`. `parseAmount` accepts a decimal comma (1–2 digits after the last comma). `Currencies.MAIN` is the 20-currency list; any other ISO currency is described from `java.util.Currency`.
- **Exchange rates:** `RatesRepository` fetches `https://open.er-api.com/v6/latest/USD` (free, no key, daily, ~160 currencies incl. AED) at most every 6 hours and keeps them in `rates.json` (phone only); offline, the last rates are used with their date. Conversions go through the dollar and round to the hundredth.
- **Currency exchange** (`ui/exchange`): the amount defaults to `moneyLeft()` (cycle left; tracking: limit left, or spent with no limit) converted into where you are; rows convert straight from the home amount so nothing is lost going there and back. Rates under 1 are shown the other way round. Favourites (max 3) are `Profile.favoriteCurrencies`, synced. "Where you are" comes from `WhereYouAre`: a manual pick (`DeviceFile.locationCurrency`, per phone), else the mobile network's country (not the SIM's: abroad it still says home), else the country approximate location last gave (`DeviceFile.locationCountry`), else home. Location (`ACCESS_COARSE_LOCATION`) is asked for once on Currency exchange, only when there's no network; the last known fix goes to Android's `Geocoder` for a country code and is never stored or sent by the app. `CountrySource` is the interface tests fake.
- **Abroad:** `AbroadCard` on both Homes when here ≠ home (hidden by `DeviceFile.showAbroadCard`, a Settings switch); taps open Currency exchange. Add entry offers home / local chips; a spend typed in the local currency is saved in the home one with `Entry.foreign = ForeignAmount(amount, currency, rate)` (rate = home units per 1 foreign; editing keeps it). History shows "$40 @ ₹87.75".
- **Changing the home currency** (Profile → Currency): `FinanceData.convertedTo(code, rate)` converts salary, limit, deductions, recurring items and history, entries, the current cycle, cycle results, Savings, Debt and transfers at today's rate in one synced write. Each entry keeps its old amount in `foreign` (a spend already paid abroad keeps its original, with the rate rebased).
- **Setup** picks the currency from `CountryDetector` (mobile network country, then SIM, then the phone's region; no permission), with a `CurrencyChip` to change it. AI prompts get `CoachContext.currencyNote()`; the CSV's amount column says the currency when it isn't rupees.

## Sign-in & backup
- **Sign in with Google** through Android's Credential Manager.
- Drive access is requested through Google's authorization API, with only the **`drive.appdata`** permission: a hidden app folder that doesn't clutter the user's Drive.
- Calls go to the **Drive REST API v3** over a plain HTTP client.
- Sync rules:
  - Every local change is uploaded to Drive. Failed uploads are retried when the phone is back online.
  - On app launch, files on Drive that are newer than the local copies are downloaded.
  - If both copies have changed, the newer `updatedAt` wins (per IDEA.md §10).
- Sync is whole-file. Each file's own `updatedAt` is kept as a Drive app property, so listing needs no downloads. Two phones editing the same file at once: the later save wins for that file.
- Only `profile.json`, `balances.json`, `ledger-*.json` and `secrets.json` sync. `summary.json`, `period-summaries.json` and `sync-state.json` stay on the phone.
- At sign-in: if the phone has no data and Drive has a backup, it is restored; otherwise the phone's data is uploaded.
- Signing in is optional in builds without a client ID (data stays on the phone), and "Continue without backup" is offered if sign-in fails.
- Before publishing: check what Google's verification requires for this permission.
- **Profile photo:** after the launch sync (and at sign-in), Drive's `about?fields=user(photoLink)` gives the account photo link; it's downloaded at 192 px only when the link changes, and kept in the app's private storage outside the data folder, so it never syncs. Signing out deletes it. Every tab's header shows it on the profile button, and Settings shows it on the profile card.

### One-time Google Cloud setup (needed for sign-in to work)
1. In a Google Cloud project, enable the **Google Drive API** and set up the OAuth consent screen with the `drive.appdata` scope (add yourself as a test user while it's in testing).
2. Create an OAuth client of type **Android**: package `com.thenummus.app` and the SHA-1 of the signing key (debug: `keytool -list -v -keystore %USERPROFILE%\.android\debug.keystore -alias androiddebugkey -storepass android`). This is what lets the app get Drive tokens.
3. Create an OAuth client of type **Web application**. Its client ID goes in `local.properties` (not committed): `google.webClientId=…apps.googleusercontent.com`. Credential Manager needs it for Sign in with Google.
   - It must be the **Web** client's ID. The Android client's ID looks the same, and using it gives error 28444 "Developer console is not set up correctly".
   - The app never uses the Web client's secret; keep it out of the code.
4. Rebuild. Without step 3 the app hides sign-in and keeps data on the phone.
5. For release builds, add a second **Android** client with the release key's SHA-1 (`gradlew :app:signingReport` prints it).

### Release builds
- Signed with a release key kept outside the repo. Its path, alias and passwords go in `local.properties` (`release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword`). Without them `assembleRelease` makes an unsigned APK.
- Code shrinking (R8) and resource shrinking are on for release.
- Every update must be signed with the same key, or it won't install over the old one. Raise `versionCode` for each build shared.

### Releasing a version (GitHub, IDEA 4.15)
1. In `app/build.gradle.kts` raise `versionCode` (+1) and `versionName` (e.g. `0.2.0`).
2. `gradlew assembleRelease` (tests first), then copy `app/build/outputs/apk/release/app-release.apk` to `TheNummus-0.2.0.apk`.
3. On GitHub (public repo `varunpandey26/thenummus`): new release, tag `v0.2.0` (the tag is the version the app compares), short "What's new" notes as the body, the APK attached. Not a draft or pre-release: those are ignored.
4. Phones find it within a day (`UpdateCheckWorker`, or About → App updates → Check now).
- How the app updates: `UpdateRepository` asks `api.github.com/repos/…/releases/latest` (no token; 60 requests an hour per IP is plenty) at most every 20 hours and keeps the answer in `updates.json` (phone only). `UpdateInstaller` downloads the `.apk` asset (GitHub URLs only), checks it's the same package signed with the same certificate as the installed app, and commits it through a `PackageInstaller` session; Android always shows its own confirm (`REQUEST_INSTALL_PACKAGES`, plus the user allowing "Install unknown apps" once). `UpdateStatusReceiver` gets the result.
- **Back up the release keystore.** Without it no update can install over existing installs, ever.
- Testers' Google accounts must be listed as test users while the consent screen is in Testing.

## Scheduled jobs
**WorkManager** runs:
- Cycle reset on salary day (it also runs on every app launch, in case a scheduled run was missed)
- Fixed deductions on their day
- Daily reminder notification to log spends
- Daily AI summary
- Sync retries

## AI (Gemini)
- Calls the Gemini API directly with the user's own key. The model is a Flash-tier one suitable for the free tier. Model names change often, so the app doesn't hard-code one: when the key is saved it lists the models that key can use and picks `gemini-flash-latest` if offered, otherwise the newest plain Flash model (no Lite, image or preview variants), and stores that choice. Saving the key again picks afresh.
- **Coach style (IDEA 7.3):** both notes share `CoachContext.RULES` (praise investments, point out avoidable spending with one change and an "about ₹X" figure, never flag needs, no product, tax or loan advice). Per-category lines give the amount, the number of spends and the "usual" whole-cycle amount, the average of the last 3 earlier cycles or months. Fixed deductions go in with their names, so a SIP is recognisable. Kept notes carry `style`; one from before `CoachContext.STYLE` is made again.
- **Investments category:** in the defaults, and added once for existing users by `ProfileDefaults.upgrade` (run in `rolledOver`, before "Other"), unless a category of that name exists. `Profile.defaultsVersion` (synced in `profile.json`) records that it was done, so a removed one isn't added back.
- One request per day: the previous day's entries, the cycle's standing and this cycle so far by category go in, and a short coach note comes back. A day with nothing logged gets a line from the app itself, without calling Gemini. The summary is cached on the phone only (`summary.json`, not synced).
- The key is **synced to Drive** in its own file, `secrets.json`, so a new phone picks it up after sign-in.
  - On the phone it is stored encrypted (Android Keystore).
  - On Drive it sits in the hidden app folder, which only this app can open, and only with the user's Google account.
  - Trade-off, accepted: anyone with access to the user's Google account could get to the key.
- With no key set, AI features are hidden.
- Keys: older keys start `AIza` (39 characters); newer authorization keys start `AQ.` and are 50+ characters. Both go in the `x-goog-api-key` header. The key box allows 300 characters with autocorrect off; pasted keys are stripped of spaces, quotes and invisible characters. When Google refuses a key, its own reason (e.g. `API_KEY_INVALID`, `SERVICE_DISABLED`, `*_BLOCKED`) is turned into a plain message.
- If the chosen model is overloaded (503) or gone (404), a call is retried once on `gemini-flash-lite-latest`.
- **Cycle summary on Trends:** one request per cycle (or month): per-category totals and counts against the usual level, the average of past cycles, the five largest spends with their notes, and how the cycle stands or ended. Not every entry. Summaries are kept on the phone only in `period-summaries.json` (the last 24). The current cycle's is made again at most once a day or on a refresh tap; a past one's only when a fingerprint of its entries changes. A cycle with no spends gets the app's own line without calling Gemini.

### Spreadsheet import
- Reads `.xlsx` itself (zip + DOM parsing, no library): every tab, shared and inline strings, and date-formatted numbers turned into `yyyy-MM-dd`. Capped at 5,000 rows.
- **Few requests (free tier).** `ImportPrompt.parts`: a file of up to 400 rows goes in one request; otherwise each tab is sent once (small neighbouring tabs share a request up to 400 rows) and a bigger tab is split into equal pieces, each with its first 3 rows as context.
- **Compact answer.** JSON mode with a schema of `{"e":[[11 strings]]}` per item: tab, row, kind letter (E/I/R/B/S), date, amount, sheet and app category, sheet and app payment, card flag, note. The prompt asks for minified JSON and shows an example. Rows that aren't entries are left out of the answer and show as skipped. Thinking is off (`thinkingBudget: 0`, retried without it if a model refuses).
- **Cut-off answers** (`finishReason: MAX_TOKENS`, or JSON that won't parse twice) split that part in two and ask again, down to 10 rows.
- **Limits.** A 429 waits for Google's `retryDelay` (at least 30 s, up to ~8 minutes in all). A per-day quota stops the import with a "try tomorrow" message; each model has its own daily quota, so the Lite fallback is tried first.
- **Background.** `SheetImporter.start` reads the file on the phone and writes `import-job.json` (phone only, not synced): the sheets, the parts and each part's answer once read. `ImportWorker` (WorkManager, expedited, foreground `dataSync` with a progress notification) runs the parts, saving after each. If it stops, Try again carries on from the first unread part. When done it posts "ready to review" (no amounts); the tap opens MainActivity with `open-import`, which opens the Import screen behind the app lock. The job file is deleted once the import is saved or discarded.
- New names Gemini made up in earlier parts are passed to later ones, so the same thing keeps the same name.
- The app checks every item: the amount must be written in that row (so Gemini can't invent figures), the date must be real and not in the future, and nothing may land in a cycle the app has already closed. Rows already in the app (same date, amount and type) are left out, counting each existing entry once.
- Nothing is saved until the user confirms the review screen. Entries carry an `importId`; an `ImportRecord` in `profile.json` lists the categories and payment methods the import created, so undo can remove them if nothing else uses them.
- Imported entries before the app's first cycle show in History as their own cycles, using today's salary day. They never touch Savings or Debt.

## Tracking mode
- `Profile.mode` is `SALARY` or `TRACKING`; `monthlyLimit` is optional. Someone who starts in tracking mode gets placeholder salary values (day 1, ₹0) that are never shown.
- In tracking mode the current cycle is the calendar month with no salary. Rolling over moves to the next month and records nothing: no `CycleResult`, no Savings or Debt change. No date is locked.
- Spending is counted by `Spending.totals`: expenses on any method minus refunds, card bill payments left out. Trends uses the same count in both modes, so a cycle's bar includes card spends.
- Switching to tracking replaces the current cycle with the month; switching to salary starts a cycle on the latest salary day, cut to start after the last closed cycle. Deductions the old cycle already handled on a date inside the new one carry over, so nothing is taken twice.
- History and Trends work from `Periods`: months in tracking mode; in salary mode the current cycle, closed cycles, and "earlier" spans for entries no cycle covered (imported, or logged while tracking).

## Recurring items
- Two lists in `profile.json`, shown as one in Settings → Recurring & renewals:
  - `fixedDeductions`: monthly payments taken automatically, unchanged from before.
  - `recurring`: everything that's only reminded. Each `RecurringItem` has a kind (`payment`, `insurance`, `renewal`, `service`), an optional "belongs to" label, an optional amount, how often in months, the next date (for insurance and renewals, the day cover or the document runs out), how many days before to remind, a category and payment method, insurance details (insurer, policy number, cover start), and its history.
  - Fixed deductions gained the same optional `group` label so they sort into the same groups.
- One editor serves both: a monthly payment with "Take it automatically" on is saved as a fixed deduction, anything else as a recurring item. Saving one removes any copy with the same id from the other list, so switching back and forth keeps one.
- **Mark done** logs an ordinary expense (when there's an amount) with the item's category and payment method, then moves the date and adds a history record linking to that entry. Suggested next date (`RecurringSchedule`):
  - Payments keep their schedule (the next step after the day paid, counted from the due date).
  - Insurance runs on from the day after cover ends, or from the renewal day if it had lapsed.
  - Renewals and services count from the day they were done.
  - Skip moves on one step and logs nothing.
- Still due adds recurring items with an amount due by the end of the cycle (or month), overdue ones included. Card-paid ones count only in tracking mode, as with deductions.
- Only data is stored; no photos or PDFs.

## Home-screen widgets
- Built with **Jetpack Glance**. Two receivers: `QuickAddWidgetReceiver` (one tile) and `FormWidgetReceiver` (full page).
- **Quick add** opens `QuickAddActivity`: a see-through activity in its own task, kept out of recent apps, showing the add-entry form in a bottom sheet. It never shows the app lock; if the app isn't set up it opens the app instead.
- **Full-page form:** widgets can't hold text boxes, so the amount comes from a keypad of widget buttons. Each tap runs an `ActionCallback` that updates the widget's own state (Glance preferences: type, amount, method, category, last message) and redraws it. Save calls `FinanceRepository.addEntry` directly, the same as the app.
- Chips: `EntryChoices` picks the 6 most used methods and categories in the last 90 days (list order breaks ties and fills in; the current choice always stays on). Both widgets and the in-app form start on the last-used payment method.
- **More** opens the Quick add sheet with the widget's type, amount, method and category as intent extras; saving there resets that widget.
- The app redraws the form widget 2 seconds after any data change, so renamed or new categories show up.

## Other features
- **App lock:** Android's BiometricPrompt, with the phone's own PIN or pattern as fallback. The app never stores a PIN itself.
  - Turning it on needs one successful check. It locks at launch and after the app has been out of sight for 30 seconds, so a quick switch to another app doesn't lock it.
  - The setting is per phone (`device.json`, not synced). On Android 13+ the recent-apps preview is hidden while it's on.
  - **Lock offer:** while `device.json` has neither `appLock` nor `lockOffered`, `NummusApp` shows `LockOfferScreen` ("Lock thenummus?") in place of Home. That covers a new setup, a restore on a new phone and existing users with the lock off. Not now, or any change to the lock (here or in Settings), sets `lockOffered`, so turning the lock off later doesn't bring the screen back. With no screen lock on the phone it offers Open phone settings and checks again on return.
- **Appearance:** Light, Dark or System default, per phone in `device.json`. On Android 12+ it's also handed to `UiModeManager.setApplicationNightMode`, so the launch screen and window background match.
  - If the phone's screen lock is later removed, the app opens without a check (there is nothing to check against) and Settings says why.
- **Charts:** drawn with plain Compose (the Trends bars and the category bar); no chart library.
- **Export:** CSV, plus a PDF summary using Android's built-in PDF support. The user picks where to save through the system file picker.
  - CSV: every entry, oldest first, with plain amounts (640.50) so spreadsheets read numbers. It starts with a UTF-8 byte-order mark for Excel, and cells starting with = + - @ are prefixed with ' so they can't run as formulas.
  - PDF: one cycle (current or closed) on A4: headline figures, spends by category, and every entry by day.
- **Notifications:** daily reminder, and recurring & renewal alerts.
  - Both are off until turned on in Settings → Reminders, which is when Android 13+ asks for the notification permission.
  - One evening job (default 9:00 PM, user can change it) sends them: the reminder says how much was logged today, one alert lists deductions due tomorrow, and another lists recurring items on their heads-up day or due that day.
  - Amounts are hidden on the lock screen. A reminder that couldn't run on time is dropped, not sent late.
  - Reminder settings are per phone, in `device.json` with app lock.
- **Delete data (Profile):** both options first ask for the phone's own unlock (a CONFIRM check through the app-lock prompt, even when app lock is off; skipped only if the phone has no screen lock), then the word `DELETE`.
  - Date range: entries dated in the range are removed. Closed cycles that overlap it are recalculated (salary = old pool − old extra income), then Savings and Debt are rebuilt from closed cycles and transfers in date order; a transfer that no longer fits is made smaller or dropped. If the stored totals don't match that history, they are adjusted by the difference instead. The changed ledgers and `balances.json` sync as usual.
  - Everything: after a 10-second cancellable countdown, the Drive files are deleted first (all but `secrets.json`); if Drive can't be reached nothing is deleted. Then `profile.json`, `balances.json`, the ledgers, the AI summaries and any import in progress are removed from the phone, and the app returns to onboarding. The Gemini key, the Google sign-in and per-phone settings stay.

## Testing
- Unit tests for every money rule in `domain`, especially cycle reset, overspend, savings/debt transfers, card bill exclusion and short-month salary days.
- Tests that files written and read back come out identical.

## Identity
- **Package name (application ID):** `com.thenummus.app` (permanent once published on the Play Store).
