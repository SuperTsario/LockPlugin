[← README](../../README_EN.md) · [Русский](../ru/architecture.md)

# Architecture

## Modules

| Package | Responsibility |
|---|---|
| `model` | Immutable block position, lock and key models; ring constraints |
| `storage` | SQLite, in-memory indexes and asynchronous audit writes |
| `item` | Item creation, PDC, texture and visual refresh |
| `gameplay` | Block groups, events, binding screen, recipes and protection |
| `command` | Administrative commands |

### State

Each lock has a stable UUID, owner UUID, protected block coordinates and kinds, door supports, a public-binding flag, key binding UUID, key name and lock state. The binding UUID is independent of the lock UUID: rebinding after `key remove` cannot reactivate previous keys.

`LockStore` indexes coordinates, active bindings and supports. Access performs an index lookup and validates at most four members. Updates are committed to SQLite before updating the indexes. Synchronous database writes are deliberate for predictable results; slow disks may cause noticeable latency. SQLite and Minecraft inventories do not share a transaction, so a power loss between saving the database and player data may require manual recovery.

PDC distinguishes items independently of their visible name. Original keys, copies and rings carry binding UUIDs. Validity does not depend on lore or scanning every item. Keys and rings have a maximum stack size of one.

### Protection

Paper event handlers limit ordinary interactions, breaking, environmental changes, piston movement, redstone activation and hopper transfers. Locking closes group door/trapdoor blocks and open container screens. Breaking a locked door support requires authorization. Dynamic recipes calculate their output from actual ingredients again at take time, instead of trusting the preview icon.

### WorldEdit and third-party plugins

WorldEdit remains an administrative tool, with no edit restrictions. There is no direct WorldEdit API dependency: reconciliation checks a bounded set of lock records against loaded blocks without forcing chunk loads. If a block disappears or changes to an incompatible kind, the entire group is removed and keys revoked (no item drops on external edits). Replacing a block with an indistinguishable type and geometry at the same coordinates cannot reliably be detected: use `lock remove` before such an edit and `lock set` after it. Other plugins with direct world or NBT access can bypass Bukkit events.

Ordinary admin bypass is granted through `lockplugin.admin`. Territory integration is deferred.

## Initial-release limitations

- Paper 26.3 on the standard main server thread; Folia is not supported.
- Stale visuals are refreshed lazily, not by scanning the entire world on disk.
- Dynamic key ring crafting requires a player at a crafting table; automated crafters are excluded.
- Duplication resistance, conflicts and visual behavior are not guaranteed until real gameplay tests have been completed. See [acceptance testing](testing.md).
- Not a security boundary against operators, NBT editors or arbitrary third-party plugins with world/item access.
