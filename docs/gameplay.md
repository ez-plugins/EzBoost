# Gameplay boosts

New installations receive the example boosts in `boosts.yml`, their slots in `gui.yml`, and settings in `gameplay.yml`. Existing files are preserved. Copy the desired entries from the packaged defaults into existing files, then run `/ezboost reload`. Grant the corresponding `ezboost.boost.<key>` permissions where a boost specifies one.

## Effects and presets

Use the effect names below in any boost's `effects` list. Multiple entries make a combo. For resource multipliers, amplifier 0 means 2x, 1 means 3x, and so on, subject to `max-multiplier`.

| Effect | Behavior |
| --- | --- |
| `fishing` | Copies the caught item. |
| `loot` | Copies listed mob drops on player kills. |
| `farming` | Copies mature crops from the configured list. |
| `mining_fortune` | Copies ore drops for listed ores, excluding Silk Touch and tracked player-placed ores. |
| `magnet` | Pulls nearby eligible dropped items toward the player. |
| `repair` | Repairs the held item periodically. |
| `phoenix` | Adds regeneration after a successful revive; enable `revive-enabled` on the boost. |
| `hunting` | Multiplies mob kill XP. |
| `night_hunter` | Multiplies melee damage against monsters during configured hours. |
| `flight` | Grants temporary flight and restores the previous flight allowance on removal. |
| `treasure` | Rolls for a bonus item when mining eligible ore. |
| `lucky_streak` | Awards multiplied mob kill XP every configured number of consecutive kills. |

The example miner and farmer presets include the new resource effects. Silver and gold mining presets demonstrate tiers. Vote and event rewards can be issued as consumable boost tokens. Potion effects and `xpboost` can be combined with these effects in one preset.

```yaml
boosts:
  festival_miner:
    display-name: "<gold>Festival Miner</gold>"
    icon: DIAMOND_PICKAXE
    effects:
      - {type: FAST_DIGGING, amplifier: 1}
      - {type: mining_fortune, amplifier: 0}
      - {type: treasure, amplifier: 0}
    duration: 300
    cooldown: 600
    cost: 0.0
    permission: ezboost.boost.festival_miner
    enabled: true
```

Add the key to `gui.yml` under `gui.slots` to display it. Categories are configured in `gameplay.yml`; `/boost categories` opens the selector. `/boost category <name>` opens a filtered view. `/boost daily` claims the configured token once per interval and requires `ezboost.daily`.

## Balance and automation

`gameplay.yml` controls the multiplier cap, event stacking (`MAX` or `ADD`), token extension cap, pulse frequency, magnet radius, repair amount, treasure chance and material, ore and crop lists, loot whitelist, streak rules, night hours, and Phoenix regeneration. Treasure chance scales with the multiplier bonus. Set `expiry-warning-seconds` to 0 to disable the warning. Its message can be customized with `boost-expiring` in `messages.yml`.

Set `auto-activate` to an ordered list of boost keys to activate the first eligible boost when a player joins or changes worlds. Normal permissions, cooldowns and costs still apply. The default empty list disables automation. Token redemption can extend the same active boost up to `max-remaining-seconds` when `extend-tokens` is enabled. Normal token activation costs still apply.

Configure `token-upgrades` with a source key, target key and count. `/boost upgrade <source>` exchanges matching inventory tokens for one target token and requires `ezboost.upgrade` and the target boost permission. Only tokens carrying the plugin's persistent token key qualify.

```yaml
gameplay:
  token-upgrades:
    mining_fortune: {target: mining_silver, count: 3}
```

## Server events

Administrators with `ezboost.admin` can run `/ezboost event start <effect> <multiplier> <seconds>`, `/ezboost event status`, or `/ezboost event stop`. Supported effects are `fishing`, `loot`, `farming`, `mining_fortune`, `hunting`, `night_hunter`, `treasure`, `lucky_streak`, and `xpboost`. One event can run at a time. Events expire by wall-clock time and are cleared on restart. The world allowlist in `gameplay.yml` further restricts the normal world settings. Players need `ezboost.event.receive`. `MAX` selects the larger personal or event multiplier; `ADD` adds their bonuses up to the cap.

## Operational notes

Placed ore tracking uses chunk persistent data. Pistons, external world editors, and other plugins that replace blocks can invalidate tracking. Review those mechanics before enabling mining rewards on competitive servers. Extra drops are spawned separately, so other plugins that rewrite drops may need integration testing. Flight can interact with other flight plugins. Test those combinations on a staging server, including Folia if used.

Potential future settings include per-world effect caps, configurable treasure reward tables, per-effect cooldowns, and event announcements. Start with the existing settings and measure usage before adding further balance controls.
