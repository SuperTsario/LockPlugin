[← README](../../README_EN.md) · [Русский](../ru/configuration.md)

# Configuration and data

After startup:

```text
plugins/LockPlugin/
├── config.yml
├── messages.yml
├── locks.db
└── logs/
    └── YYYY-MM-DD.log
```

| Setting | Default | Description |
|---|---:|---|
| `sounds` | true | Enables short interaction sounds |
| `reconcile-period-ticks` | 20 | Interval for checking lock groups against loaded blocks |
| `reconcile-groups-per-pass` | 100 | Maximum groups inspected per pass |
| `refresh-period-ticks` | 40 | Interval for refreshing online players' items |
| `admin-reach` | 6 | Targeted command range, clamped to 1–32 blocks |
| `lock-head-texture` | empty | textures.minecraft.net URL; an empty/invalid value selects the default |

Restart to apply changes. `messages.yml` configures Action Bar messages and copy/stale lore. Item titles, administrative messages and some UI text remain in the code. The default in-game language is Russian.

## Audit log

Separate UTF-8 files are organized by calendar day in the server's timezone. Lines contain the action type, actor or automation source, and identifiers/coordinates when available. Events include installation, binding, toggling, master key use, access denials, revocation, removal, copying, ring crafting/disassembly, smelting and admin commands.

Shift-crafting is logged as a craft event rather than an exact count of items. Furnaces and automated crafters do not reliably expose a player actor, so the automation type and location are recorded. The most recent 1000 lines are accessible via `/lockplugin logs`. Older files are not automatically deleted; configure retention and backups for your server.

Do not manually edit `locks.db` while the plugin is active. SQLite uses WAL mode and synchronous transactions.
