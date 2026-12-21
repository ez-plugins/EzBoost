# Boost recipes

These examples use existing EzBoost features. Back up your configuration first.
Add the entries below **inside** the existing `boosts:` section of
`plugins/EzBoost/boosts.yml`. Use unique keys. If you already have a
`boosts:` section, keep just one such section.

```yaml
  vote_reward:
    display-name: "<aqua>Vote Reward</aqua>"
    icon: SUGAR
    effects:
      - type: SPEED
        amplifier: 0
    duration: 180
    cooldown: 300
    cost: 0.0
    enabled: true

  vip_perk:
    display-name: "<gold>VIP Mining</gold>"
    icon: GOLDEN_PICKAXE
    effects:
      - type: HASTE
        amplifier: 0
    duration: 600
    cooldown: 900
    cost: 0.0
    permission: "ezboost.recipe.vip"
    enabled: true

  event_reward:
    display-name: "<light_purple>Event Reward</light_purple>"
    icon: RABBIT_FOOT
    effects:
      - type: JUMP_BOOST
        amplifier: 0
    duration: 300
    cooldown: 600
    cost: 0.0
    enabled: true
```

For GUI placement, add available slot numbers under the existing
`gui.slots` in `gui.yml`. The default 45-slot layout has space at 10, 16
and 19 if unchanged. Avoid assigning the same slot twice.

Run `/ezboost reload`, then `/ezboost doctor` to check the loaded settings.
Amplifier 0 means level I. Durations and cooldowns are in seconds and are
subject to `limits.yml`.

## Vote rewards

Have your vote plugin execute `ezboost give <player> vote_reward 1` from
the console, replacing `<player>` with that plugin's player-name placeholder.
The recipient right-clicks the token to activate it. The player must be
online when the command runs. For offline votes, configure your vote plugin
to queue delivery until login. Test a vote with a non-operator account.

## Rank perks

Grant `ezboost.recipe.vip` and `ezboost.use` to your VIP group using
your permissions plugin. Members can run `/boost vip_perk` or use the GUI.
Check access with `/ezboost doctor <online-player>`. Remove the permission
from a test account to confirm the boost is locked.

## Event rewards

At the end of an event, run `ezboost give <player> event_reward 1` from
the console for each winner. Players choose when to redeem their tokens.
This recipe awards individual tokens and does not start a server-wide event.
For automated rewards, use the event plugin's console command integration.
