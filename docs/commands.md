---
title: Commands
nav_order: 2
description: "All /boost and /ezboost commands with syntax, arguments, and permissions"
---

# EzBoost Commands
{: .no_toc }

## Table of contents
{: .no_toc .text-delta }

1. TOC
{:toc}

---

This document details all commands provided by EzBoost, including syntax, arguments, permissions, and usage examples.

## Player Commands

### `/boost`

- **Description**: Opens the boosts GUI where players can browse and activate available boosts. If the GUI is disabled, displays usage information.
- **Permission**: `ezboost.use`
- **Usage**: `/boost`
- **Example**:

  ```text
  /boost
  ```

  Opens the interactive boosts menu.

### `/boost <boostKey>`

- **Description**: Directly activates a specific boost by its key, bypassing the GUI.
- **Permission**: `ezboost.use` + `ezboost.boost.<boostKey>` (per-boost permission)
- **Usage**: `/boost <boostKey>`
- **Example**:

  ```text
  /boost speed
  ```

  Activates the "speed" boost if available and permitted.

### `/boosttop`

- **Description**: Displays the top boost buyers leaderboard, ranked by total boosts purchased.
- **Permission**: `ezboost.top`
- **Usage**: `/boosttop`
- **Example**:

  ```text
  /boosttop
  ```

  Shows the all-time top boost buyers.

## Admin Commands

### `/ezboost stats [player]`

View your boost statistics with `ezboost.stats` (enabled by default).
To inspect an online player, also grant `ezboost.stats.others` (operators by default)
or its alias `check.booster`. The console can specify a player as well.
The count uses the boost leaderboard's recorded activations, including free boosts.

### `/ezboost doctor [player]`

Requires `ezboost.admin`. Run from the console or in game to inspect loaded
boost settings, effect names, limits and economy availability. Supply an
online player to check their `ezboost.use` and per-boost permissions.
Checks cover base boosts. World and region overrides need separate testing.
After editing files, run `/ezboost reload` before running diagnostics.
The command reports issues without changing configuration or permissions.

See [boost recipes](boost-recipes.md) for vote, rank and event examples.

### `/ezboost create`

- **Description**: Opens the admin GUI for creating and managing boosts. Allows administrators to define new boosts with effects, durations, cooldowns, and more.
- **Permission**: `ezboost.admin`
- **Usage**: `/ezboost create`
- **Example**:

  ```text
  /ezboost create
  ```

  Opens the boost creation interface.

### `/ezboost reload`

- **Description**: Reloads all configuration files and messages at runtime without restarting the server.
- **Permission**: `ezboost.reload`
- **Usage**: `/ezboost reload`
- **Example**:

  ```text
  /ezboost reload
  ```

  Reloads boosts.yml, gui.yml, messages.yml, and other config files.

### `/ezboost give <player> <boostKey> [amount]`

- **Description**: Gives boost token items to a player. Tokens can be redeemed by right-clicking them to activate the boost.
- **Permission**: `ezboost.give`
- **Usage**: `/ezboost give <player> <boostKey> [amount]`
- **Parameters**:
  - `<player>`: The target player's name
  - `<boostKey>`: The key of the boost to give tokens for
  - `[amount]`: Optional amount of tokens (default: 1)
- **Example**:

  ```text
  /ezboost give Steve speed 5
  ```

  Gives 5 speed boost tokens to player Steve.

For detailed permissions documentation, see [docs/permissions.md](permissions.md).

## Notes

- Boost keys are case-insensitive.
- Players must have both `ezboost.use` and the specific `ezboost.boost.<key>` permission to activate a boost.
- The admin GUI (`/ezboost create`) provides an intuitive interface for creating boosts without editing config files directly.
- Boost tokens are consumable items that players can right-click to activate boosts instantly.</content>
<parameter name="filePath">/home/niels/gyvex/EzBoost/docs/commands.md
