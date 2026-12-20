[← README](../../README_EN.md) · [Русский](../ru/gameplay.md)

# Gameplay

## Supported blocks

- All wooden and copper doors and trapdoors, including waxed and oxidized variants. Iron doors and trapdoors are excluded.
- Regular chests, trapped chests and all copper chest variants.
- Barrels and all shulker box colors.

Groups are determined at installation: both halves of a door, paired doors with the same facing and opposite hinges, or both halves of a double chest. Newly placed blocks are not automatically added to a lock. A chest placed next to a protected chest is kept separate; to protect a new pair together, remove the old lock, create the pair and install a lock.

## Installation and use

| Step | Action |
|---|---|
| 1 | Hold a lock in your main hand and right-click a block. The lock item is consumed. |
| 2 | Hold a blank key and right-click the same block. Only the installer can bind its first key. |
| 3 | Enter a short name (1–40 characters) in the anvil screen and click the result: Ключ "Name". |
| 4 | Right-click with the matching key to lock; right-click again to unlock. |
| 5 | Once unlocked, interact normally with the block without plugin items. |

Installation and binding do not lock the block. Locking physically closes doors and trapdoors in the group and closes container screens. Unlocking does not physically open them. Double doors share a lock state, but normal right-click opens each door independently.

Plugin items are used in the main hand. The offhand does not run special actions, preventing two state changes from one click. Left-click remains vanilla breaking.

## Removal and revocation

Any player with normal build access may break an unlocked block. A locked block may be broken by its owner or an administrator. Ownership does not grant ordinary opening without a key, but it lets the owner recover from losing all keys by removing the lock. OP status does not bypass right-click protection either; intentional access uses a command or master key. Supporting blocks beneath locked doors are protected too.

Breaking a group member normally drops one blank lock and releases the remaining members. All previous keys become invalid. A stale original can be rebound; a stale copy is red and cannot be rebound or added to a ring, but may be smelted. Stale entries already in a ring remain red until the ring is disassembled.

Validity changes immediately. Item visuals refresh on chunk load, inventory opening, pickup and periodically for online players; offline inventories are not scanned.

## Master key

A master key toggles any **bound** lock; whoever holds the item can use it. Unbound locks do nothing. Master key issuance and each successful use are logged.
