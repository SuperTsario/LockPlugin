[← README](../../README_EN.md) · [Русский](../ru/recipes.md)

# Recipes

## Lock

Crafting table: 4 copper ingots, 1 tripwire hook and 1 lever.  
Output: one decorative head named «Замок» (Lock).

| | | |
|:---:|:---:|:---:|
| 🟠 Ingot | Hook | 🟠 Ingot |
| — | — | — |
| 🟠 Ingot | Lever | 🟠 Ingot |

## Key

Crafting table: 3 copper ingots and 2 copper bars.  
Output: one blank «Ключ» (Key), using a trial key.

| | | |
|:---:|:---:|:---:|
| 🟠 Ingot | 🟠 Ingot | 🟠 Ingot |
| — | Copper bars | — |
| — | Copper bars | — |

## Copying

Use an ordinary anvil:

| First slot | Second slot | Output |
|---|---|---|
| Active original key | 1 copper ingot | 1 copy with «Копия» lore |

Cost: zero experience levels. The original remains in the first slot. Copies, stale originals and master keys cannot be copied. Normal anvil renaming of plugin items is disabled.

## Key rings

Shapeless crafting-table recipes:

- 2–9 active copies → a ring (ominous trial key).
- Ring + 1–7 active copies → extended ring, up to 9 distinct bindings in total.
- Ring alone → paper confirmation icon. Left/right-click or shift-click the output: the paper is not granted, the ring is consumed and all stored copies return to inventory. Overflow drops beside the player.

A ring stores names and identifiers. Duplicate bindings are rejected regardless of display name. Originals cannot be placed in rings. Existing stale entries are returned as stale copies on disassembly. Automated crafters do not support dynamic ring operations.

## Smelting

| Input | Output | XP |
|---|---|---:|
| Original (blank, active or stale) | 1 copper nugget | 0 |
| Any copy | 1 copper nugget | 0 |
| Any ring | 1 copper ingot | 0 |

Ordinary furnace: 200 ticks; blast furnace: 100. Master keys and vanilla trial keys do not match LockPlugin's smelting recipes.
