[← README](../../README_EN.md) · [Русский](../ru/testing.md)

# Initial-release acceptance

`mvn test` runs the model and SQLite tests. They cover ownership, single binding, UUID revocation on reset, rejection of locking an unbound lock, ring capacity and uniqueness, and loading/removing records across restarts.

1.0.1 adds regression tests using mocked Paper objects: both interaction channels, hands, OP and owner, matching/wrong keys, inventory opening, scoped admin views, door synchronization, redstone and non-destructive lock lookup. These tests do not replace a real Paper server.

The gameplay checks below require a real Paper 26.3 server and two non-operator players plus a separate admin. This checklist is not automatically marked as passed.

| Check | Expected result |
|---|---|
| Lock and key recipes, including shift-click and recipe book | Correct ingredient consumption and items |
| Right-click installation on every supported variant | One lock consumed; block remains accessible until locked |
| Anvil binding | Free; cancelling, leaving or dying does not grant a bound key or destroy the blank |
| Unrelated player attempts first binding | Denied; item preserved |
| Right-click blank/original/copy/ring/master | Only matching items toggle; unbound locks do not lock |
| Special items in both hands | No double toggle; plugin items cannot open vanilla vaults |
| Upper/lower and paired doors with different hinges | Shared lock state; ordinary opening remains independent |
| Double/copper/trapped chests; adjacent placement | Both halves protected; new adjacent chest remains separate |
| Waxing and copper oxidation | Lock survives unchanged geometry |
| Copying, rapid clicks, Shift, hotkeys, full inventory | One ingot gives one copy; original preserved; no extra items |
| Rings of 2, 9, 10 copies and duplicates | Only 2–9 distinct active copies create a ring |
| Add and disassemble with stale copies and full inventory | Exact contents, red stale entries, no paper granted |
| Automated crafter | Static recipes work; dynamic rings are blocked |
| Furnace/blast furnace, vanilla keys, master | Only permitted items smelt; zero XP |
| Hoppers and hopper minecarts | Insertion and extraction blocked for locked containers |
| Redstone/buttons/levers, pistons, TNT, fire, door support | Locked group survives; owner/admin can remove it |
| Removal by breaking part of a double block | Exactly one blank lock; entire group released |
| Restart, chunk boundary, offline player, ender chest | Bindings persist; stale visuals refresh on access |
| OP right-clicks a locked chest and either door half with an empty hand | Denied; `open` allows only the targeted view or physical door |
| Repeated denied right-clicks on both sides, with/without an item and after relog | Both door halves keep the same state and stay closed |
| All admin commands and a stolen master key | Commands restricted; physical master works for its holder |
| WorldEdit changes | Admin editing is unrestricted; removed/incompatible groups reconciled |
| Audit | Significant actions appear in daily log and `logs` |

Also test survival and creative modes, rapid toggling, simultaneous use by two players, closing containers with cursor items and disconnecting during operations.
