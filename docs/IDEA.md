# thenummus — Product Idea

> *Nummus* — Latin for "coin".
> Status: idea approved (2026-12-07). Tech stack under discussion.

## 1. What it is

thenummus is a personal finance app for Android built around your **salary cycle**, not the calendar month.

You set your salary day and amount once. Each salary day the dashboard resets to **100%**, and it drops as you log what you spend. At the end of every cycle, whatever is left over goes to **Savings**, and any overspend goes to **Debt**.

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
| **Fixed deduction** | A recurring monthly expense (rent, EMI, SIP, subscription) with a set amount and day. |
| **Savings** | Running total of leftover money from past cycles. |
| **Debt** | Running total of overspend from past cycles. |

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

### 4.5 Fixed deductions
- The user sets each one with a name, amount, category and day of month.
- On its day, it is **deducted automatically** as a salary spend, **once per cycle**. If the user deletes that entry (for example, rent wasn't paid this month), it is not added again that cycle.
- Before its day, it shows as committed (see 4.2).
- A deduction paid by credit card becomes a card spend and isn't counted as committed salary money.
- Day 29–31 falls on the month's last day in shorter months. In the rare short cycle that has no matching day, the deduction falls on the cycle's last day.

### 4.6 Credit cards
- The Card dashboard is separate and lists everything spent by credit card.
- The app does **not** track credit limit, billing period or due date.
- Card spends **are included** in the category breakdown and the AI summary.
- Paying the card bill is logged as a **salary spend**. It is left out of the category breakdown, because those spends were already counted when the card was swiped.

### 4.7 Refunds & cashback
- A refund or cashback can be logged as money coming back in.
- On a salary payment method, it adds back to the pool. On a card, it reduces the card spend total.
- It also reduces that category's total in the breakdown.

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
- Categories: online food orders, essential needs, personal needs, home needs, bills & utilities, travel, health, entertainment, other.
- Payment methods: UPI, cash, debit card, bank transfer, credit card.

## 6. Screens

1. **Onboarding:** Google sign-in, then salary day and amount. If a backup already exists on Drive, it's restored.
2. **Home dashboard**
   - Big remaining % for the current cycle (or the in-debt amount)
   - Pool, spent, committed and days left in the cycle
   - Breakdown by category (salary and card spends)
   - **AI summary of yesterday** (only when a Gemini key is set)
   - Quick view of Savings and Debt totals
3. **Add / Edit entry**
4. **Card dashboard:** card spends, card refunds and bill payments
5. **Savings & Debt:** totals, history of what each cycle added, and moving money between the two
6. **Fixed deductions:** add, edit and remove recurring monthly expenses
7. **History:** past cycles, their entries and how they ended
8. **Profile:** salary day and amount
9. **Settings**
   - Manage categories
   - Manage payment methods
   - Gemini API key
   - App lock (PIN / fingerprint)
   - Daily reminder to log spends
   - Export data (CSV / PDF)
   - Backup & sync status

## 7. AI (Gemini)

- **Optional.** The user enters their own Gemini API key in Settings. Without a key, AI features are hidden and the rest of the app works as normal.
- Most users will be on the **free tier**, so AI use is kept small and focused:
  - **Daily summary:** a short write-up of the previous day's spending, shown on the Home screen.
- There is **no AI chat**. Other insights (trends, comparisons, end-of-cycle recap) are calculated by the app itself, without AI.

## 8. Backup & sync

- One Google account = one user's data.
- Every change is synced to that user's Google Drive.
- When the app opens on any phone signed in with the same account, it pulls the latest data from Drive.
- Reinstalling the app or switching phones loses nothing: sign in and everything is restored.

## 9. Out of scope (for now)

- Credit card limits, billing periods, due dates or statement matching
- Reading bank SMS or connecting to bank accounts
- AI chat or open-ended questions
- Shared or family accounts
- Investment or portfolio tracking
- Multiple currencies

## 10. Assumptions to confirm

These weren't discussed directly. They are sensible defaults and can be changed:

- **Currency:** INR only for the first version.
- **Short months:** if the salary day is 29–31 and the month is shorter, the cycle resets on the month's last day.
- **Two phones edited offline at the same time:** the most recent change wins.
- **Changing the salary amount mid-cycle** applies from the next cycle. Changing the salary day applies from the next reset.

## 11. Decided for the tech phase

- Data is stored in master **JSON files** that act as the database, and those files are what gets backed up to Google Drive.
