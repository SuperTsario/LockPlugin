[Русская версия](README.md)

# LockPlugin

**Physical locks and keys for Minecraft roleplay servers.**  
Developed for [STFG Team](https://stfg.ru) · Paper 26.3 · Java 25

![Version](https://img.shields.io/badge/version-1.0.1-informational)
![Paper](https://img.shields.io/badge/Paper-26.3-lightgrey)
![Java](https://img.shields.io/badge/Java-25-orange)

LockPlugin adds lockable doors, chests and other blocks without client mods or resource packs. A key is a physical item: it can be handed to someone, copied, lost or stolen. Locks have no in-world entity or display, and survive server restarts.

## Features

- Wooden and copper doors and trapdoors, regular, copper and trapped chests, barrels and shulker boxes.
- A single lock for both door halves, double chests and paired double doors.
- Named original keys, anvil copies and reusable rings holding 2–9 copies.
- An administrative master key usable by anyone who possesses it.
- Protection against normal breaking, explosions, redstone, pistons and hoppers.
- Automatic key revocation after a lock is removed or its binding is reset.
- SQLite storage, separate audit logs, Russian in-game messages and minimal visual effects.

## Quick start

1. Install JDK 25 and Maven 3.9+.
2. Build from the project root:

   ```bash
   mvn clean package
   ```

3. Copy `target/LockPlugin.jar` to your Paper 26.3 server's `plugins/`.
4. Start the server and check the plugin's startup log.

In game, right-click a supported block with a lock, then right-click with a blank key and enter a name in the anvil screen. Right-click once more with the bound key to lock the block.

> **1.0.1 status:** protection and door fix; test release. Run the [acceptance checklist](docs/en/testing.md) before deploying to a live server. Third-party compatibility, duplication resistance and visuals need in-game testing.

## Documentation

| Section | Description |
|---|---|
| [Installation and build](docs/en/installation.md) | Requirements, upgrades, backups |
| [Gameplay](docs/en/gameplay.md) | Locking and access rules |
| [Recipes](docs/en/recipes.md) | Items, crafting and smelting |
| [Commands](docs/en/commands.md) | Administration |
| [Permissions](docs/en/permissions.md) | Ownership, permissions and bypass |
| [Configuration](docs/en/configuration.md) | Settings, logs and data |
| [Architecture](docs/en/architecture.md) | Implementation and limitations |
| [Testing](docs/en/testing.md) | Automated and manual acceptance tests |


[Changelog](CHANGELOG_EN.md)

## Development

```bash
mvn test
mvn clean verify
```

The base package is `ru.stfg.lockplugin`. Code comments and JavaDoc are in English. GitHub Actions builds and tests changes.

Project authorship: **STFG Team**.

Decorative head texture: [Lock, Minecraft-Heads #2634](https://minecraft-heads.com/custom-heads/head/2634-lock) (Elsweyr). The plugin references its Mojang texture URL rather than distributing a local image. Configure a different URL if needed.

No project license was selected. The maintainers should choose distribution terms before publication.
