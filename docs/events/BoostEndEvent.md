---
title: BoostEndEvent
parent: Events
nav_order: 2
description: "Event fired when a boost expires or is cancelled – fields and usage"
---

# BoostEndEvent Class Reference
{: .no_toc }

## Table of contents
{: .no_toc .text-delta }

1. TOC
{:toc}

---

## Overview
`BoostEndEvent` is fired when a boost is about to end for a player. This event is cancellable, allowing plugins to prevent the boost from ending. It provides full context, including the player and the `BoostDefinition`.

## Package
`com.skyblockexp.ezboost.event`

## Class Declaration

```java
public class BoostEndEvent extends Event implements Cancellable {
    public BoostEndEvent(Player player, String boostKey, BoostDefinition boostDefinition);
    // ...
}
```

## Key Methods & Fields

- `Player getPlayer()` – The player whose boost is ending.
- `String getBoostKey()` – The unique key of the boost.
- `BoostDefinition getBoostDefinition()` – The full boost definition.
- `boolean isCancelled()` – Whether the event is cancelled.
- `void setCancelled(boolean cancel)` – Cancel or allow the boost end.

## Usage Example

```java
@EventHandler
public void onBoostEnd(BoostEndEvent event) {
    if (event.getBoostKey().equals("guardian")) {
        event.setCancelled(true); // Keep this boost's effects in place
    }
}
```

## Notes

- Fired on expiry, replacement, revive, death (when `keep-boost-on-death` is
  `false`) and when a reload disables the active boost. It can fire twice for one
  death or reload, so keep handlers safe to repeat.
- The definition can be `null` if a reload removed the boost.
- Cancelling an expiry keeps the effects and skips disable commands, but EzBoost
  no longer tracks the boost as active.
