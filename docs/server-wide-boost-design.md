# Global boosters

## Status

Plan. Player-bought global boosters are not implemented.

## What exists today

`/ezboost event start` runs one server-wide multiplier started by an
administrator (`GameplayBoosts`). It covers the resource, XP and combat
multipliers, but not potion effects. It has no price, queue or announcement,
and it is lost on restart. Global boosters should extend this, so there is one
server-wide system and not two.

## First version

- **Definitions** in a new `global.yml`: key, display name, icon, effects,
  duration, cost, permission to buy and per-buyer cooldown.
- **Buying** with `/boost global <key>` or a GUI page, paid through Vault.
- **Queue:** one booster runs at a time. Later purchases wait in order, up to a
  configured limit. A full queue refuses the sale before charging.
- **Effects:** the existing multipliers first, then potion effects.
- **Visibility:** broadcast on start and end naming the buyer, and a boss bar
  with the time left.
- **Persistence:** the running booster and the queue are stored with their
  buyer, price paid and seconds remaining. Downtime does not count against
  the duration.
- **Refunds:** `/ezboost event stop` refunds the unused share, and clearing the
  queue refunds in full. Offline buyers are refunded too.
- **Stacking** with personal boosts keeps the current `MAX` or `ADD` setting
  and multiplier cap.

Not in this version: team boosters, several boosters at once, syncing across
servers, and hooks into other plugins.

## Build order

Each step can ship on its own.

1. **Persistent events.** Move the event into its own service with stored
   state. The admin command keeps working and now survives restarts.
2. **Visibility.** Boss bar, broadcasts and PlaceholderAPI values for the
   booster name, buyer, time left and queue length.
3. **Buying and queue.** `global.yml`, the command, charging and refunds.
4. **Potion effects.** Apply on join and world change with the remaining time.
   Remove only effects the booster applied, as personal boosts do.
5. **GUI page.**

## Rules for the implementation

- Start and end each booster under a unique ID, so a delayed task cannot act on
  one that was stopped or replaced.
- On Folia, coordinate on the global region scheduler and touch each player only
  from their entity scheduler.
- Write storage on the storage thread. Save a purchase before announcing it.
- Keep booster state separate from personal boost state.

## Tests

Cover buying with too little money, a full queue, queue order, restart during a
booster, stop and refund, join and world change, permission denial, overlap
with a personal boost, and cleanup that leaves unrelated effects. Check Paper
and Folia on a real server.

## Open decisions

| Question | Proposed |
|---|---|
| Does downtime count against the duration? | No |
| Can players who join mid-booster benefit? | Yes |
| Can one player queue several? | Yes, limited by the cooldown |
| Do global boosters appear on `/boosttop`? | Yes, as one purchase each |

Before step 3, ask a few server owners whether their players would pay for a
booster that benefits everyone.
