# The Nummus — Product Idea

> *Nummus* — Latin for "coin".
> Status: idea approved (2026-12-07). Tech stack under discussion.

## 1. What it is

The Nummus is a personal finance app for Android built around your **salary cycle**, not the calendar month.

You set your salary day and amount once. Each salary day the dashboard resets to **100%**, and it drops as you log what you spend. At the end of every cycle, whatever is left over goes to **Savings**, and any overspend goes to **Debt**.

Not everyone has a fixed salary day. For them there's a second way to use the app, **Just track spending**: no salary and no salary day, just a record of what was spent, where, how and how much, month by month, with an optional monthly limit (see 4.8).

Your data belongs to you. You sign in with Google, and everything is backed up to **your own Google Drive**, the same way WhatsApp backs up chats. There's no outside server.

## 2. Who it's for

- First, the author, for their own day-to-day money tracking.
- Later, the general public through the Play Store, once development is done.

## 3. Core concepts

| Concept | Meaning |
|---|---|
| **Cycle** | The period from one salary day to the day before the next. |
| **Pool** | All money available this cycle: salary plus any extra income added during the cycle. |
| **Salary spend** | Any expense paid from your own money (UPI, cash, debit card, bank transfer…). It reduces the pool. |
| **Card spend** | Any expense paid by credit card. It's tracked on the Card dashboard and does **not** reduce the pool. |
| **Card bill payment** | Paying the credit card bill. It **is** a salary spend and reduces the pool. |
| **Recurring item** | Anything that comes back on a date: a payment (rent, gym, Prime), an insurance (bike, health), a renewal (PUC, passport, licence) or a service (bike servicing). The app reminds before it's due. |
| **Fixed deduction** | A recurring monthly payment (rent, EMI, SIP) that is taken automatically on its day. |
| **Savings** | Running total of leftover money from past cycles. |
| **Debt** | Running total of overspend from past cycles. |
| **Mode** | How the app is used: **Budget by salary** (everything above) or **Just track spending** (calendar months, no salary). |
| **Monthly limit** | In tracking mode, an optional spending target for each calendar month. |

## 4. Rules

### 4.1 Salary cycle
- The user sets the **salary day** (day of month) and **salary amount** in Profile. Both can be changed at any time.
- A new cycle starts on the salary day itself. It doesn't wait for the money to arrive.
- When a new cycle starts, the pool is set to the salary amount and the dashboard shows **100%**.

### 4.2 The 100% dashboard
- **Remaining %** = (pool − salary spends) ÷ pool.
- **Extra income** (freelance, bonus, etc.) added mid-cycle increases the pool. Example: salary ₹30k plus freelance ₹10k makes the pool ₹40k, so the % goes up.
- If spending goes past the pool, the dashboard shows the cycle as **in debt** and displays the overspent amount.
- **Committed money:** fixed deductions still due this cycle are shown as committed, so the % doesn't look healthier than it really is.

### 4.3 End of cycle (reset)
On salary day:
1. The previous cycle's final balance is calculated (pool − salary spends).
2. **Positive** balance → added to **Savings**.
3. **Negative** balance → added to **Debt**.
4. A new cycle starts at 100%. Debt is **never** deducted from the new cycle automatically.
5. If the app wasn't opened for a while, every missed cycle is closed in order when it next opens, with that cycle's fixed deductions applied first.

### 4.4 Savings & Debt
- Both are running totals that build up across cycles.
- The user can **move money between them** manually, for example using savings to clear debt.
- Debt is repaid inside the Debt section. It never carries over into a cycle automatically. Debt paid off by other means can also be recorded there.
- Neither total can go below zero.

### 4.5 Recurring items

One list for everything that comes back on a date. Fixed deductions are part of it.

**Kinds of item**

| Kind | Examples | What's kept |
|---|---|---|
| **Payment** | rent, EMI, SIP, gym, Prime, school fees | amount, how often, next date, category, payment method |
| **Insurance** | bike, car, health, life | what it covers (e.g. "Bike · MH12AB1234"), insurer, policy number (optional), premium, start date, end date |
| **Renewal** | PUC, passport, driving licence, vehicle registration | expiry date, fee (optional) |
| **Service** | bike or car servicing, AC servicing | how often, next date, cost of each service and a note on what was done |

- **Belongs to (optional):** a label such as "Bike", "Car", "Me" or "Mom". Items with the same label are grouped together, so the bike's insurance, PUC and servicing sit side by side.
- **How often:** every 1, 3, 6 or 12 months, or a custom number of months or years. Insurance and renewals come back when they expire (for example every 12 months, or 10 years for a passport).
- **Only data is kept.** No photos or PDFs of policies or documents, so the backup stays small.

**Monthly payments taken automatically (fixed deductions)**
- A payment every 1 month can be set to **Take it automatically**. This is how the fixed deductions already in the app work, and they move into this list unchanged.
- On its day, it is **deducted automatically** as a salary spend, **once per cycle**. If the user deletes that entry (for example, rent wasn't paid this month), it is not added again that cycle.
- Before its day, it shows as committed (see 4.2).
- One paid by credit card becomes a card spend and isn't counted as committed salary money.
- Day 29–31 falls on the month's last day in shorter months. In the rare short cycle that has no matching day, the deduction falls on the cycle's last day.

**Everything else: remind, then the user marks it done**
- Nothing is added or set aside automatically. The app only reminds.
- **Reminders:** a notification a chosen number of days before the date, and again on the day. Defaults: payment 3 days, service 7 days, insurance 15 days, renewal 30 days. Each item can change its own.
- **Overdue:** an item past its date and not marked done stays at the top of the list and on Home, marked overdue, until it's done or skipped.
- **Mark done** (paid, renewed or serviced): the user confirms the date (today by default) and the amount, which can differ from last time. Then:
  - if there's an amount, it's logged as a normal expense with the item's category and payment method (a card payment becomes a card spend)
  - the next date moves forward (for insurance, the new start and end dates are asked for)
  - it's added to the item's **history**, so the user can see, for example, the bike premium go from ₹1,800 to ₹2,100, or every service with its date, cost and note
- **Skip this time:** moves the date forward without logging anything (for example, a gym month not renewed).
- **Committed money:** an item with an amount that falls due in the current cycle (or month, when a limit is set) and isn't done yet counts as committed, as in 4.2.

### 4.6 Credit cards
- The Card dashboard is separate and lists everything spent by credit card.
- The app does **not** track credit limit, billing period or due date.
- Card spends **are included** in the category breakdown and the AI summary.
- Paying the card bill is logged as a **salary spend**. It is left out of the category breakdown, because those spends were already counted when the card was swiped.

### 4.7 Refunds & cashback
- A refund or cashback can be logged as money coming back in.
- On a salary payment method, it adds back to the pool. On a card, it reduces the card spend total.
- It also reduces that category's total in the breakdown.

### 4.8 Just track spending (second mode)

For people who don't want to enter a salary or salary day and only want to see where their money goes.

- **Setup:** after sign-in, the user picks a mode: **Budget by salary** or **Just track spending**. Tracking mode asks for nothing else.
- **Months, not cycles:** everything is grouped by calendar month (1st to the month's last day).
- **Logging is the same:** amount, type, payment method, category, date (today by default) and note. Extra income can be logged too.
- **What counts as spent:** every expense counts in the month it happened, including credit card spends. A card bill payment does **not** count, because those spends were already counted when the card was swiped. Refunds reduce what was spent.
- **Home** shows, for this month:
  - total spent, and money in (income) if any
  - where it went, one bar per category (4.16), and card spends
  - how it compares with last month
- **Optional monthly limit:**
  - The user can set a monthly limit (for example ₹20,000), change it or remove it at any time in Settings.
  - With a limit, Home shows the coin: the % of the limit left this month, and "over the limit by ₹X" when it's passed.
  - Income doesn't raise the limit. The limit is a target for spending, not money available.
  - Nothing carries over: each month starts fresh. There is no Savings or Debt in this mode.
- **Recurring items** work the same as in salary mode (4.5): monthly payments set to be taken automatically are added on their day, and everything else is reminded and marked done. With a limit set, those still to come this month show as committed, as in 4.2.
- **Nothing is locked:** entries from any month can be edited or deleted, since nothing has been carried into Savings or Debt.
- **Hidden in this mode:** salary, the Savings & Debt section and its tab, and cycle closing.
- **Spreadsheet import** works the same, except that every month counts normally (there are no "earlier months, History only"). Salary rows are still skipped.

**Switching modes** (Settings, any time):
- **Tracking → salary:** the user enters salary day and amount. The salary cycle starts from the latest salary day on or before today; entries in it count towards the 100%. Earlier months stay in History, for looking back, like imported months. Savings and Debt start at ₹0.
- **Salary → tracking:** the current cycle isn't closed. Savings and Debt are kept but hidden, and come back unchanged if the user switches back. History shows calendar months.

### 4.9 Trends (both modes)

A tab that shows how spending changes over time.
- Spending per period (salary cycles in salary mode, calendar months in tracking mode), with the average.
- **Interactive chart:**
  - **Zoom:** a switch above the chart, **1M · 3M · 6M · 1Y · All**. 1M shows each *day* of one cycle (or month), 3M each *week* of three, 6M and 1Y each cycle, All every cycle there is. Pinching the chart steps in or out a level.
  - **Moving through time:** a quick sideways flick on the chart (or the ‹ › arrows by the range) moves to older or newer periods. Swipes elsewhere on Trends still change tabs.
  - **Views:** **Bars** (rounded, with the average as a dashed line), **Wave** (a smooth line with a soft fill) and **Pace** (the running total, day by day: this period, the one before as a faint line, and, on 1M, the salary or limit as a dotted line; for the period in progress, a dotted guess of where it ends at the current rate).
  - **Reading it:** press and slide along the chart; a thin line and a bubble show the date and amount. Lifting the finger keeps that point chosen, and the header, tiles and top categories below show it (a day, a week or a cycle), compared with the one before.
  - **Fixed payments:** on 1M, "Hide fixed payments" leaves out entries made from recurring payments, so rent day doesn't dwarf the rest.
  - In salary mode a "month" is the salary cycle; weeks and days sit inside it.
- The top categories over those periods, and which ones went up or down compared with the period before.
- Card spends per period.
- In salary mode, each closed cycle also shows what it added to Savings or Debt.
- **AI summary** (only with a Gemini key, see 7.2): by default Trends shows an AI summary of the current cycle (or month). Tapping a past bar shows an **"AI summary of this cycle"** button; tapping it shows that cycle's summary in the same card.

### 4.10 Appearance

- Settings has **Light**, **Dark** and **System default** (the default, which follows the phone).
- The choice belongs to the phone it's set on and isn't synced.

### 4.11 Your currency, travelling abroad, and exchange rates

**Your home currency**
- Each user has one **home currency**: the currency their salary comes in. Everything is kept in it: salary, entries, limits, Savings and Debt. Someone in India uses rupees, someone in Germany euros, someone in Dubai dirhams.
- **At setup** the salary screen shows the currency of the country the phone is in (e.g. €). A chip beside the amount lets them pick another. In tracking mode, it's on the mode screen.
- People already using the app keep **rupees**.
- **Changing it later** (Profile → Currency), e.g. after moving from India to Germany: after a confirm that shows the rate, **every amount is converted** at that day's rate: salary, limits, recurring items, all entries, Savings and Debt. Each converted entry keeps a note of its old amount (e.g. "was ₹3,500"). It's synced like any other change.
- **How amounts are written:** rupees keep lakh grouping (₹1,00,000). Other currencies follow the phone's region style, e.g. 1.234,56 € on a German phone, $1,234.56 on a US one.
- The AI notes and the spreadsheet import use the home currency too.

Everything below works from the home currency. "Abroad" means in a country whose currency isn't the home currency, so a German user visiting India sees rupees.

Other currencies are only a way of **seeing** that money, and of **entering** a spend made abroad.

**Where you are**
- The app works out the country from the mobile network the phone is on, which needs no permission. When you land abroad and the phone joins a local network, the app knows.
- Only when there's no mobile network (Wi-Fi only, no SIM) does it ask for **approximate location**, once, saying why. Only the country is used, and it never leaves the phone.
- If neither works, or it's wrong, **Currency exchange** lets the user pick the country by hand ("Automatic" is the default).

**Exchange rates**
- **Plain market rates**, fetched once a day from a free rates service (no account or key needed), covering every major currency including the UAE dirham.
- Only a request for the day's rates goes out; none of the user's amounts or location.
- Rates are kept on the phone, so with no internet the last ones are used, with their date shown ("rates from 10 Dec").

**On Home, while abroad**
- When the country's currency isn't the home currency, Home shows a small card under the top section, e.g. for a rupee user *"You're in Germany · about €850 left · ₹1 = €0.0106 · rates from 10 Dec"*.
- The amount is what's left of the cycle (salary mode), or what's left of the month's limit, or what's been spent this month when no limit is set (tracking mode).
- Tapping it opens Currency exchange. Back home the card goes away by itself.
- A **"Show local currency while abroad"** switch in Settings hides the card for those who don't want it.

**Currency exchange screen** (Settings, right under Profile)
- **Amount box at the top,** in the currency of where you are (the home currency at home, euros in Germany). It starts filled with **your money left**, converted, e.g. "€850". The user can type any other amount to check it; a small currency chip beside it changes which currency the typed amount is in. "Reset" puts the money left back.
- **The list:** the 20 main currencies, the home currency always included, e.g. US dollar, UAE dirham, euro, British pound, Saudi riyal, Singapore dollar, Japanese yen, Australian dollar, Canadian dollar, Swiss franc, Qatari riyal, Kuwaiti dinar, Omani rial, Bahraini dinar, Malaysian ringgit, Thai baht, Chinese yuan, Hong Kong dollar, New Zealand dollar, Indian rupee. Each row shows the flag and country, the rate against the amount's currency (e.g. "€1 = ₹94.20"), and what the amount comes to (e.g. "₹80,070"). So a rupee user in Germany with €850 left sees on the India row what that is in rupees right now.
- The country you're in is left out of the list (it's the amount at the top).
- **Favourites:** a star on any row, up to **3**. Favourites show as three cards at the top, above the list, each with the converted amount large and the rate under it. A fourth star asks which one to replace.
- Favourites are synced with the rest of the user's settings.

**Logging a spend abroad**
- While abroad, the Add entry amount has a **currency switch**: the home currency and the local one (e.g. ₹ and $). In $, the user types 40 and sees "≈ ₹3,510" under it.
- It's saved **in the home currency** at that day's rate, and the entry keeps the original "$40 @ ₹87.75", shown on the entry in History and when editing.
- Editing keeps the original rate unless the foreign amount is changed.
- Totals, the 100%, Savings and Debt all use the home-currency amount.

### 4.12 About The Nummus

The last row in Settings is **About The Nummus** (with the version, e.g. "Version 0.1.0"). It opens a page that tells people why the app exists, what it promises about their privacy, and who made it. Every line on it must be true of the app as built: it says what the app does, never more.

**Top:** the coin logo, "The Nummus", the line *"Your salary, down to the last rupee. Your data, never anyone else's."* and the version.

**Why we're here**
> Most money apps want something from you: your SMS inbox, your bank login, your email, your attention for ads, or your data to sell. We think that's backwards. The Nummus is built on a simple idea: your salary is a full tank at the start of every cycle, and you should always know how much of it is left. No feeds, no ads, no upsells. Just you, your money, and the truth about where it goes.

**Your privacy, in plain words** (cards with an icon each)
1. **Your data lives in your own Google account.** It's kept on your phone and backed up to a hidden app folder in *your* Google Drive. We run no servers of our own. We have no copy, no database of users, and no way to see your money even if we wanted to.
2. **We can't see your other Drive files.** The app asks Google only for its own private app folder, nothing else in your Drive, Gmail or Photos.
3. **We don't read your SMS, emails or notifications.** No inbox scanning, no bank messages, no "read all notifications" access. You log what you spend, so nothing is read behind your back.
4. **No bank logins, no card numbers, no passwords.** The app never asks for them and never connects to your bank.
5. **No ads, no trackers, no analytics.** The app has no advertising or analytics code and builds no profile of you. Nothing is sold, because nothing is collected.
6. **Your AI, your key.** Gemini is optional and runs on *your own* free Gemini key, straight from your phone to Google. The key is encrypted on your phone (Android Keystore) and synced only to your own Drive app folder. No middleman sees your spending.
7. **Locked behind your fingerprint.** The optional app lock uses your phone's own fingerprint, face or PIN. The home-screen widgets only add spends and never show your balance, and reminders hide amounts on the lock screen.
8. **Delete means delete.** Delete a date range or everything, from your phone and your Drive backup, whenever you want.
9. **Location only when it has to, and only the country.** Used only if your phone has no mobile network while abroad, and only after you allow it, to work out which currency you're spending. The location is never stored or sent anywhere by the app.

**What leaves your phone, and where it goes** (a short, honest list)
- Your finance data → your own Google Drive app folder (when signed in).
- The day's spending summary → Google Gemini, under your key, only if you turned AI on.
- A plain request for today's exchange rates → open.er-api.com. Nothing about you is in it.
- A check for a new version of the app → GitHub, once a day. Nothing about you is in it.
- That's all.

**Why people choose The Nummus**
- **Built around your salary, not the calendar.** Cycles run from payday to payday, so "this month" means your money.
- **One number that matters:** the 100% meter shows how much of your salary is left at a glance.
- **Savings and Debt that carry over:** what you don't spend goes to Savings; overspending is tracked as Debt, honestly.
- **Credit cards done right:** card spends count when you spend, not when the bill is paid.
- **Recurring payments, insurance and renewals** remembered for you, with a heads-up before they're due.
- **Or just track your spending**, if you don't want a salary budget.
- **A money coach, not a chatbot:** a short daily note that praises good habits (SIPs, gold, investments) and points out where money slips away.
- **Bring your old spreadsheet** in with one import.
- **Any currency, and abroad too:** see what's left in the local currency, log spends in it, and check live market rates.
- **Home-screen widgets** to log a spend in seconds.
- **Works offline.** Logging, budgets and history need no internet; backup catches up when you're back (only AI and fresh exchange rates need a connection).
- **Change phones, lose nothing:** sign in and it's all back.

**Built by VR Web Devs**
> The Nummus is designed and built by **VR Web Devs**, a small team that makes software the way we'd want to use it: simple, honest and respectful of your data.
> **vrwebdevs.com** (tappable, opens in the browser)

**Bottom:** "Made with care by VR Web Devs · Version 0.1.0".

### 4.13 Welcome slides

A short tour of why The Nummus is worth it, shown **once per phone**, right before Home the first time: after sign-in and setup (or restoring a backup) and after the "Lock The Nummus?" screen. People who already use the app see it once after this update too.

- **4 slides**, swiped left and right, with dots showing where you are.
- Each slide has a big illustration in the app's style (an icon on a soft coloured disc, with the gold coin where it fits), a short title and two or three lines.
- **Skip** at the top right on every slide goes straight to Home.
- **Next** on slides 1–3; the last slide's button is **Go to Home**.
- Back on slide 1 does nothing (there's nowhere to go back to); on later slides it goes to the previous slide.

**Slide 1: Your salary, as a full tank** (the coin meter at 100%)
> Every payday starts at 100%. Spend through the cycle and always see what's left. What you save carries over to Savings; overspending is tracked honestly as Debt.

**Slide 2: Private by design** (shield)
> Your data stays on your phone and in your own Google Drive. We never read your SMS, emails or notifications, never ask for bank logins, and show no ads. We run no servers of our own.

**Slide 3: Nothing catches you off guard** (calendar)
> Credit card spends count when you spend. Rent, insurance, renewals and services remind you before they're due. A short daily coach note shows where money slips away.

**Slide 4: Log it in seconds, anywhere** (the gold + coin)
> Add a spend from your home screen with the widgets, even offline. Travelling? See what's left in the local currency and log spends in it.

### 4.14 Widgets page

A **Widgets** group in Settings, just above **About**, with one row: **Home-screen widgets** ("2 widgets"). It opens a page that explains both widgets (see 5.1) and helps add them.

- One card per widget, each with a small picture of it, what it does, and an **Add to home screen** button:
  - **Quick add:** "The gold + on your home screen. Tap it and the add-entry form opens over your home screen; the app itself doesn't open."
  - **Add entry (full page):** "The whole form with a keypad, on its own home-screen page. Swipe to it, type the amount, pick how you paid and what it was for, Save."
- **Add to home screen** asks the phone's launcher to place the widget (Android shows its own "Add to home screen?" box). If the launcher can't do that, the button is replaced by the steps below.
- **How to add one yourself:** 1. Touch and hold an empty spot on your home screen. 2. Tap **Widgets**. 3. Find **The Nummus**. 4. Drag Quick add or Add entry where you want it. (Tip: give the full-page form its own page.)
- A note at the bottom: "Widgets only add entries. They never show your balance or past spends, so your numbers stay behind the app lock."

The **About** page also mentions the widgets: the "Home-screen widgets" reason says "Log a spend in seconds. See Settings → Widgets to add them."

### 4.15 App updates (from GitHub)

The app isn't on the Play Store for now: each version is published as a **release on GitHub** (the public `thenummus` repository), with the signed APK attached. The app finds new versions itself and updates in two taps. It can't update silently: Android asks the user to confirm any update of an app installed outside the Play Store.

**Checking**
- Once a day, in the background, the app asks GitHub for the latest release. Nothing about the user is sent.
- It also checks when the **App updates** section is opened, and on **Check now**.
- A release is newer when its version (from the tag, e.g. `v0.2.0`) is higher than the installed one.

**Telling the user**
- A small **Update available** card on Home: "The Nummus 0.2.0 is ready" with **Update** and **Later**.
- **Later** hides the card for 3 days; it comes back after that, or straight away when an even newer version is out.
- One **notification** per new version ("The Nummus 0.2.0 is ready to install"), only if the phone allows the app's notifications. Tapping it opens the App updates section.
- Updates are never forced: the app works the same on an old version.

**App updates section** (in About, just above "Built by VR Web Devs")
- "You're on 0.1.0" and either "Up to date · checked today at 9:40" or "0.2.0 is available".
- When there's an update: the release's **What's new** notes from GitHub, its size, and **Update**.
- **Check now** at any time.

**Updating (one tap, then Android's confirm)**
1. **Update** downloads the APK inside the app, with progress ("Downloading… 4.2 of 9.8 MB"). Leaving the screen doesn't stop it.
2. The app checks the file is signed with the **same key** as the installed app, and refuses it otherwise ("This file isn't from The Nummus, so it wasn't installed."). Android checks this again itself.
3. The first time only, Android asks to allow The Nummus to **Install unknown apps**; the app explains why before sending the user there, and carries on when they come back.
4. Android shows its own **Update this app?** box; the user taps **Update**. The app closes, updates, and all data stays (same app, same key).
- No connection, a failed download or a refused file shows a clear message and **Try again**.
- The downloaded file is deleted after a failure, and left-overs are cleared the next time the app starts (Android closes the app while it updates).

**Releasing a version** (how the developer does it)
- Raise the version (name and number), build the signed release APK, create a GitHub release tagged `v0.2.0` with the APK attached and short "What's new" notes.
- The release key must stay backed up somewhere safe: without it, no update can ever install over the app again.

**About page changes:** "What leaves your phone" gains the GitHub check, and the update permission is explained in the App updates section.

### 4.16 Where it went: one bar per category

Home's "Where it went" lists **every category** with spending this cycle, one line each. There is no "N more".

- **Each line:** the category's colour dot and name with the percentage in a small pill (tinted in the category's colour) right after it; under them the bar, with the amount in bold at its end.
- **What 100% means:**
  - Salary mode: this cycle's pool (salary plus any extra income), the same pool the coin uses. Rent of ₹20,000 out of ₹1,00,000 fills 20% of its bar.
  - Tracking mode: the monthly limit, when one is set. Without a limit, each category's share of what was spent.
- **Quarter marks:** faint marks at 25%, 50% and 75% split each bar into four parts.
- **Order:** the categories used **most often** this cycle come first (daily food, groceries, travel). Once-a-month ones such as rent, SIP or an EMI sink to the bottom, even when they are the biggest. When two have the same count, the bigger amount goes first.
- **Total spent** at the top, set apart in a tinted panel with a bigger amount and a thicker bar, and "Includes ₹X on cards" under it (card spends count here when swiped, but against the coin only when the bill is paid). A small "BY CATEGORY" label follows. Total is everything spent against the pool. It can go past 100% (102%, 105%, 110%). The part past 100% is red, with "₹X over salary" (or "over the limit").
- **Over salary, per category:** spends are added up in date order. Once the total passes 100%, the money spent after that point shows as a red end on that category's bar, with "₹X over". This shows which categories took the cycle into debt. A single category above 100% fills its bar and shows the real figure, e.g. "112%".
- **What counts:** card spends count, as before; card bill payments don't (those spends were already counted). Refunds lower the category.
- Nothing spent yet: the line "Nothing spent yet this cycle" stays as it is.

- **Trend after the bar:** a small triangle sits between the end of the bar and the amount; the pill shows only the percentage. It compares with the last cycle (or last month) **up to the same day**, so the 11th is compared with the 11th. ▲ red: spent more; ▼ green: spent less. Within 5% either way counts as the same and shows no triangle, as does nothing to compare with (first cycle, or a category not used last time). Total gets one too.

**Cards page:** "By category" uses the same lines, with 100% being everything spent on cards this cycle. It has no Total line and no red part; its trend compares card spends with last cycle's to the same day.

## 5. Logging an entry

One **Add** button, always within reach. Each entry has:
- **Amount**
- **Type:** expense / extra income / refund-cashback
- **How it was paid:** UPI, credit card, cash, etc. (*editable list*)
- **What it was for:** online food order, essential needs, personal needs, home needs, etc. (*editable list*)
- **Date** (defaults to today; can be backdated)
- **Note** (optional)

Every entry can be **edited or deleted** later, while its cycle is still running.

- Dates can go back to the start of the current cycle, but not into the future.
- Once a cycle closes, its entries are **locked**, because their balance has already gone to Savings or Debt.
- Removing a category or payment method hides it from new entries, but past entries keep showing its name.

The app starts with these defaults, all editable:
- Categories: online food orders, essential needs, personal needs, home needs, bills & utilities, travel, health, entertainment, investments, other.
- **Investments** (SIP, gold, mutual funds, stocks, FD, PPF and the like) is added once for people already using the app, unless they already have a category with that name. It counts as money spent from the cycle like any other category, but the AI coach treats it as a good move (see 7.3).
- Payment methods: UPI, cash, debit card, bank transfer, credit card.

### 5.1 Home-screen widgets

Two widgets for logging without opening the app. Both only **add** entries: they never show a balance, a total or past entries, because everything else stays behind the app lock. For the same reason they don't ask for the app lock themselves.

**Quick add (+):** a one-tile widget with the gold + coin.
- Tapping it opens the add-entry form as a sheet over the home screen. The app itself doesn't open; the home screen stays visible, dimmed, behind it.
- The form is the same as the in-app one: type, amount, how it was paid, what it was for, date and note.
- **How it was paid** starts on the method used for the last entry.
- Save closes the sheet with a short "₹250 added" message. Tapping outside or pressing back cancels without saving.

**Full-page form:** a large widget meant to fill its own home-screen page, so a swipe to that page shows the form.
- Android widgets can't hold a text box, so the amount is entered on a **keypad built into the widget** (0–9, decimal point, delete), shown in large figures above it.
- **Type** switch with every type the app has: Expense, Income, Refund, Card bill. The rest of the form follows the type, as in the app (no category for income; card bills only offer non-card methods).
- **How it was paid** and **What it was for:** the 6 most used of each, as chips, plus **More** for the rest. "Most used" counts entries in the last 90 days; with too few entries, the list order fills in. How it was paid starts on the last-used method.
- **Save** logs it for today and resets the widget to ₹0. The widget says when something is missing (no amount, no category).
- A **note**, another date, or a category or method outside the 6 goes through **More**, which opens the Quick add sheet with what's been entered so far.
- Each keypad tap redraws the widget, so it feels a touch slower than the in-app keypad. How big it can get depends on the phone's launcher.

Entries from widgets follow the same rules as any other entry and sync the same way. Saving works offline.

## 6. Screens

1. **Onboarding:** Google sign-in, then the mode. Budget by salary asks for salary day and amount; Just track spending asks for nothing more (the monthly limit can be set later). If a backup already exists on Drive, it's restored.
   - **Last step: app lock.** A "Lock The Nummus?" screen asks whether to turn on the app lock, which uses the phone's own fingerprint, face, PIN or pattern (the app keeps no PIN of its own).
     - **Turn on app lock** shows the phone's check once; when it passes, the lock is on and Home opens.
     - **Not now** goes straight to Home. It can be turned on later in Settings → App lock.
     - If the phone has no screen lock, the screen says so, offers **Open phone settings** to set one up, and **Not now**.
   - The choice is per phone, like the lock itself: after restoring on a new phone, the screen shows again.
   - People already using the app see this screen once, on their next launch, if the lock is off.
   - Failed attempts, lockouts and a forgotten phone PIN are handled by the phone itself.
2. **Home dashboard**
   - Big remaining % for the current cycle (or the in-debt amount), shown as **liquid in the coin**: gold filling the share left (by area). It stays level as the phone turns, sways and settles when moved, and ripples when shaken. Overspent: red liquid, as much as the share overspent (a thin layer at least). The motion sensor runs only while Home is open; with animations turned off in the phone's settings the coin stays still and level. The percentage is two-tone, cut along the surface: white over the empty part, dark over the gold, so it stays clear wherever the liquid is.
   - Pool, spent, committed and days left in the cycle
   - Where it went: one bar per category, salary and card spends (see 4.16)
   - **Abroad:** a card with what's left in the local currency (see 4.11)
   - **AI coach on yesterday** at the top of the cards, under the overspent warning if there is one (only when a Gemini key is set; see 7.3)
   - Quick view of Savings and Debt totals (tapping it opens Savings & Debt)
   - In tracking mode: this month's spent and money in, the limit coin if a limit is set, the breakdown and the change from last month (see 4.8)
   - **Coming up:** recurring items due in the next 30 days and any that are overdue (for example "Bike insurance · ₹2,100 · in 12 days"), one at a time in a carousel: most urgent first, swipe left or right, it loops round, and a dot per item shows where you are. Tapping one opens it, to mark it done. "All N" opens the full list. Hidden when nothing is coming up.
3. **Add / Edit entry**
4. **Card dashboard:** card spends, card refunds and bill payments
5. **Savings & Debt:** totals, history of what each cycle added, and moving money between the two
6. **Recurring & renewals** (opened from its own section in Settings, not a tab): every recurring item grouped by "belongs to" and sorted by next date, with add, edit, remove, mark done, skip and each item's history (see 4.5)
7. **History:** past cycles, their entries and how they ended
8. **Profile:** the Google account and backup (sign in, sign out, Back up now, last backup), then salary day and amount (salary mode) or the monthly limit (tracking mode), then **Currency** (the home currency; changing it converts everything, see 4.11), then **Delete data** (see 8.1)
9. **Trends:** spending by day, week, cycle or month, zoomable, as bars, a wave or a pace line (see 4.9)
10. **Settings**
   - **Currency exchange** (right under the profile card): money left in the 20 main currencies, an amount box and up to 3 favourites (see 4.11)
   - Mode: Budget by salary or Just track spending
   - **Recurring & renewals** section: the list from screen 6, with what's next (for example "4 items · next: Gym in 3 days"); this replaces the Fixed deductions row
   - Appearance: Light, Dark or System default
   - Show local currency while abroad (on by default)
   - Manage categories
   - Manage payment methods
   - **Gemini AI** section: API key, how to get one, daily summary switch, and Import from a spreadsheet (once a key is set)
   - App lock (PIN / fingerprint)
   - Daily reminder to log spends, and recurring item reminders (one switch for all of them; this replaces "Fixed deduction alerts")
   - Export data (CSV / PDF)
   - Google account and backup live on the Profile screen, opened from the profile card at the top

Outside the app: the two home-screen widgets (see 5.1).

**Bottom bar** (the same in both modes): **Home · Cards · + · Trends · History**. Swipe left or right anywhere on a tab to move to the next or previous one (Home and History are the ends; sideways scrollers like Coming up take their own swipes). Back from another tab returns to Home. Slide up on the + to open Add entry (the button lifts with the thumb); pull the top of Add entry down to close it. Trends takes the place the Savings & Debt tab has today. In salary mode Savings & Debt opens from its tile on Home; in tracking mode that tile isn't shown.

## 7. AI (Gemini)

- **Optional.** The user enters their own Gemini API key in Settings. Without a key, AI features are hidden and the rest of the app works as normal.
- Most users will be on the **free tier**, so AI use is kept small and focused:
  - **Daily coach note:** a short take on the previous day's spending, shown on the Home screen (see 7.3).
  - **Cycle coach note on Trends** (see 7.2 and 7.3).
  - **Spreadsheet import** (see 7.1).
- There is **no AI chat**. Other insights (trends, comparisons, end-of-cycle recap) are calculated by the app itself, without AI.

### 7.1 Spreadsheet import

For people who already track their money in a spreadsheet, so they don't start from zero.

- **Unlocks with the Gemini key.** "Import from a spreadsheet" appears in Settings only once a Gemini key is saved.
- **File:** an Excel file (.xlsx) picked from the phone. **Every tab** is read; a sheet kept as one tab per month works as is.
- **Any layout.** Gemini works out which column is the date, amount, category, payment method, note and type, whatever the columns are called.
- **Each row becomes a normal entry:** expense, extra income, refund-cashback or card bill payment, with its date, amount, category, payment method and note.
- **Categories and payment methods are matched first.** A name that means the same as an existing one ("Groceries" → essential needs, "GPay" → UPI) goes into the existing one. A name with no match is added as a new category or payment method.
- **Skipped rows:** salary rows (the salary comes from Profile), totals, blank rows and headers, rows with no date or amount, future-dated rows, and rows dated in a cycle the app has already closed (its balance has already gone to Savings or Debt).

**How the sheet is read (kept small for the free tier):**
- **As few Gemini requests as possible.** A small file, or a file with one tab, goes in **one request**. A file with several tabs goes **one tab per request**. A very big tab is split into parts, each sent once.
- **One answer per request.** The request shows Gemini a sample of the answer it must give, and asks for every entry in the tab back as one minified JSON (no spaces), using short field names, so the answer costs as few tokens as possible.
- **No "thinking".** Gemini's extra reasoning is switched off for import; it uses up the quota and doesn't help here.
- **Too big for one answer?** If Gemini's answer is cut off, that part is split in two and asked again.
- **Nothing is lost on a hiccup.** Tabs already read are kept. If Gemini's per-minute limit is hit, only the unfinished part waits and tries again.
- **Runs in the background.** The user can leave the app and use the phone. A notification shows progress ("Reading tab 2 of 3") and, when done, "Your import is ready to review" with no amounts. Tapping it opens the app (behind the app lock) at the review screen. The read result is kept until the user imports or discards it, even if the app is closed.

**Review before saving.** Nothing is saved until the user checks a summary, for example "214 entries · 3 new categories · 5 rows skipped". There they can:
- rename a new category, or merge it into an existing one
- fix a wrong match
- see which rows were skipped and why
Then they tap **Import**.

**Where the entries go:**
- **Current cycle:** imported entries count like any other. They lower the %, appear in the breakdown and stay editable.
- **Earlier months:** grouped into past cycles by the current salary day and shown in **History**, marked as imported. They are for looking back only:
  - They **do not change Savings or Debt**.
  - They show what was spent and earned, but no remaining %, because the salary for those months isn't known.
  - Like any closed cycle, their entries are locked.

**Safety:**
- **No duplicates.** An entry already in the app (same date, amount and type) isn't added again, so importing the same sheet twice is harmless. This also catches a fixed deduction the app already applied this cycle.
- **One-step undo.** The whole import can be undone together.
- **Privacy notice first.** Before sending, the app explains that the sheet's contents go to Google's Gemini using the user's own key.

### 7.2 Cycle summary on Trends

- **What it says:** a coach's take in 3–5 short lines, in the style of 7.3: what helped this cycle (investments, categories kept down), what hurt (the one or two avoidable categories that grew most against the average, with amounts), and one specific change for the next cycle with a rough "you'd keep about ₹X" figure. It doesn't repeat the totals the screen already shows.
- **Current cycle:** shown on Trends by default. Made again at most once a day, or when the user taps refresh.
- **Past cycles:** made only when the user taps "AI summary of this cycle". Kept once made, so opening it again costs nothing; made again only if that cycle's entries change.
- **What Gemini sees:** totals per category, the average of past cycles, and the largest spends with their notes. Not every entry.
- **No key:** the card and button are hidden.

### 7.3 How the AI coach talks

The dashboard already shows what was spent, so the AI doesn't repeat it. It reads the spending the way a sensible, money-wise friend would: what's helping, what's hurting, and what one change would keep money in hand.

- **Praise what builds wealth.** Money put into the Investments category, a SIP or other investment deduction, or an entry whose note says SIP, gold, mutual fund, stocks, FD, PPF, RD or insurance is called out as a good move.
- **Point out what drains it.** It looks for spending that's easy to cut, such as:
  - frequent food delivery and eating out
  - several online shopping orders close together
  - impulse or late-night buys, and repeat small spends that add up (coffee, snacks, rides)
  - a category well above its usual level
- **Never criticises needs.** Rent, bills, groceries, health, school fees, EMIs and the like are not flagged.
- **A rough saving figure.** When it points out a habit, it gives one realistic, specific change and about how much it would keep, e.g. "cooking for 2 of the 3 orders would have kept about ₹600". Figures are rounded and called "about"; they are a guide, not a promise.
- **Patterns, not just one day.** For the daily note it also sees the cycle so far for those categories (for example "4th food order this week", "₹3,200 on shopping so far vs ₹1,800 usually"), so it can spot habits.
- **Tone:** crisp and polite, never shaming or preachy. Speaks to the user as "you". No lists, emoji or markdown.
- **Daily note (Home, "Yesterday"):** 2–3 short sentences. On a day with nothing worth flagging (only needs, or an investment), one line of specific praise.
- **Limits:** it doesn't recommend specific funds, stocks, schemes or products, and doesn't give tax or loan advice. It only comments on the user's own spending habits.
- **What Gemini sees:** the same as before (yesterday's entries with category, method and note; for Trends, category totals, averages and the largest spends), plus this cycle's per-category totals and counts and the usual per-cycle level for each category.

## 8. Backup & sync

- One Google account = one user's data.
- Every change is synced to that user's Google Drive.
- When the app opens on any phone signed in with the same account, it pulls the latest data from Drive.
- Reinstalling the app or switching phones loses nothing: sign in and everything is restored.

### 8.1 Deleting data

A **Delete data** section in Profile, with two options. Both start with the phone's own check (fingerprint, face or PIN), even if the app lock is off.

**Delete everything**
1. Authenticate.
2. A 10-second countdown, which can be cancelled.
3. A clear warning: everything is deleted for good, from this phone and the Google Drive backup, and can never be recovered.
4. The user types `DELETE` in capitals; only then does the Delete button turn on.
5. All data goes: entries, salary and profile, categories, payment methods, recurring items, Savings and Debt, imports and settings, on the phone and on Drive. The **Gemini key is kept**, and the user stays signed in to Google. The app then starts again from first-time setup.

**Delete a date range**
1. Pick a start and an end date. The app shows what's inside, for example "143 entries from 1 Jun to 30 Sep will be deleted".
2. Authenticate, then type `DELETE` (no countdown).
3. Only **entries** in the range go: expenses, income, refunds, card bill payments and auto deductions. Categories, payment methods, recurring items and salary settings stay.
4. **Closed cycles are recalculated:** Savings and Debt are worked out again as if those entries had never existed.
5. The change syncs to Drive like any other.

## 9. Out of scope (for now)

- Credit card limits, billing periods, due dates or statement matching
- Reading bank SMS or connecting to bank accounts
- AI chat or open-ended questions
- Shared or family accounts
- Investment or portfolio tracking
- More than one home currency at a time (for example a salary in rupees and another in dirhams); see 4.11
- Rate charts, rate alerts, or a bank's markup on top of the market rate

## 10. Assumptions to confirm

These weren't discussed directly. They are sensible defaults and can be changed:

- **Currency:** INR only for the first version.
- **Short months:** if the salary day is 29–31 and the month is shorter, the cycle resets on the month's last day.
- **Two phones edited offline at the same time:** the most recent change wins.
- **Changing the salary amount mid-cycle** applies from the next cycle. Changing the salary day applies from the next reset.
- **Tracking mode, card spends:** counted in the month they're swiped; card bill payments don't count as spending (otherwise the same money would count twice).
- **Tracking mode, income:** shown as "money in" next to what was spent, but it doesn't raise the monthly limit.
- **Tracking mode, limit:** one limit for every month; changing it applies to the current month straight away.
- **Daily AI summary in tracking mode:** talks about the month so far (and the limit, if set) instead of the salary cycle.
- **Mode and limit are synced** across phones (they're part of the profile); the appearance choice is per phone.
- **Recurring items:** only monthly payments can be taken automatically; insurance, renewals, services and payments every few months are always reminded and marked done.
- **Recurring items, reminder time:** notifications go out at the same time as the daily reminder (9 PM by default).
- **Recurring items, services:** tracked by date only, not by kilometres on the odometer.
- **Recurring items are synced** to Drive with the rest of the data; the reminders switch is per phone.
- **Existing fixed deductions** become monthly payments set to be taken automatically, with nothing else changed.

## 11. Decided for the tech phase

- Data is stored in master **JSON files** that act as the database, and those files are what gets backed up to Google Drive.
