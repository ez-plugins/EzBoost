# Server-wide event boosts

## Status

Design proposal. The existing token recipes can reward individual players.
Server-wide activation is not implemented. Validate demand before adding
commands or persistent data.

## Validate demand

Ask interested server owners which event they would run, how many players
would participate, and whether the effect should include players who join
mid-event. Ask about economy costs, permissions and existing alternatives.
Collect feedback through the project issue tracker or an opt-in discussion.
Start with a manual event using existing token rewards and compare setup
effort. Prioritize a prototype when multiple owners describe a recurring need.

## Proposed first version

- An administrator starts a named event with a configured boost and a
  duration, and can inspect or stop it. Require a dedicated permission.
- Scope events to one server process. Apply only to eligible online players
  in allowed worlds and regions. Evaluate eligibility again on join and
  world change, including the configured boost permission.
- Keep event effects separate from personal boost state. Initially reject
  overlapping server-wide events and define an explicit policy for conflicts
  with personal effects. Never remove an unrelated potion effect.
- Use an absolute expiry timestamp and a unique event ID. Joining players
  receive only the remaining duration. Stop and expiry are idempotent.
  Decide whether restart cancels or restores events before implementing
  persistence. The initial prototype can cancel on restart.
- Avoid per-player purchases, cooldowns and token consumption for events.
  Any future paid event needs a separate transaction policy.

## Folia scheduling

Keep event metadata in thread-safe state. Use the global region scheduler
for event coordination and each player's entity scheduler for effect
application and removal. Do not access player state from the global task.
Check the event ID and expiry again inside each scheduled task to prevent
stale work after stop or replacement. Handle disconnects and retired
schedulers without retrying indefinitely. Cancel tasks and clean up owned
effects on shutdown.

## Acceptance tests

Cover start, duplicate start, stop, expiry, join, disconnect, world change,
permission denial, personal boost conflicts and server shutdown. Test on
Paper and Folia with players in different regions. Verify that unrelated
effects survive cleanup and that a delayed task cannot reactivate a stopped
event.
