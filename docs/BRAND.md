# thenummus — Brand kit ("Coin")

> Approved 2026-12-07. Visual source: the design canvas "thenummus mockups" (Brand kit and Screens pages).
> Code: `app/src/main/java/com/thenummus/app/ui/theme/`.

## Idea
Your salary is a coin. It fills up on salary day and empties as you spend. The logo, the Home meter and the app icon all show that coin.

## Logo
- **Mark:** an indigo coin with a gold rim, partly filled with a gold wave.
- **Wordmark:** `thenummus`, always lowercase, Plus Jakarta Sans ExtraBold, −1px tracking at 32px.
- **Clear space:** the coin's radius on every side.
- **App icon:** the mark on indigo (adaptive); a monochrome version for themed icons.

## Colour

### Light
| Token | Hex | Use |
|---|---|---|
| primary | `#3B2BD9` | indigo; headers, confirm buttons, selected items |
| primaryDeep | `#2A1EA8` | pressed state; the inside of the coin |
| onPrimaryMuted | `#D6D1FF` | secondary text on indigo |
| primarySoft | `#E8E5FF` | secondary buttons, tonal chips |
| gold | `#FFC93C` | the money fill; the Add button |
| goldSoft / goldText | `#FFF1C7` / `#8A6100` | AI summary badge |
| ink | `#17142E` | text |
| muted | `#5D5880` | labels |
| background | `#F5F4FA` | screen background |
| surface | `#FFFFFF` | cards |
| outline | `#E6E3F2` | borders, dividers (`#F0EEF7` inside lists) |
| savings bg / text | `#DDF7F2` / `#0B4F47` | savings, income, refunds |
| debt bg / text | `#FFE3D6` / `#7A2C0B` | debt, overspend, delete |
| overspent rim | `#FF9F7A` | the coin's rim when the cycle is overspent |

### Dark
| Token | Hex |
|---|---|
| header | `#241C7A` |
| primary | `#8B7FFF` |
| gold | `#FFC93C` (same) |
| background | `#100E1F` |
| surface | `#1B1830` |
| outline | `#2B2747` |
| ink / muted | `#F1EFFF` / `#A6A1C8` |
| savings / debt | `#5EDBC6` / `#FF9F7A` |

### Category colours, assigned in this order
Orange `#FF7A45` · Teal `#14B8A6` · Pink `#E5489A` · Gold `#FFC93C` · Indigo `#3B2BD9` · Sky `#3B9EFF` · Lime `#7BC043` · Violet `#9B5DE5` · Slate `#8A8FA3`

Colour is never the only signal: a name and an amount always sit beside it.

## Type: Plus Jakarta Sans (OFL)
| Style | Size / weight |
|---|---|
| Display (amounts) | 38 / 800, −1 tracking |
| Heading | 24 / 800 |
| Screen title | 22 / 800 |
| Title | 16 / 700 |
| Body | 14 / 500 |
| Label | 12 / 600 |

Amounts use tabular figures.

## Shape & spacing
- Corner radius: 10 · 14 · 18 · 22 · 32. The header's bottom corners are 32.
- Spacing on a 4px grid. Screen side padding is 20.
- Card shadow: y 2, blur 10, ink at 6%.
- Touch targets are at least 44px.

## Rules for buttons and colour
- **Gold** is only for adding money moves (the Add button).
- **Indigo** confirms (Save, Start tracking).
- **Coral** is only for delete and debt.

## Voice
Friendly, short, never preachy. Say what happened and what's left: "₹640 on food yesterday.", not "You overspent again!"
