[← README](../../README_EN.md) · [Русский](../ru/installation.md)

# Installation and build

## Requirements

- Paper for Minecraft 26.3 and Java 25.
- For development: JDK 25 (not just a JRE), Maven 3.9+, access to Maven Central and Paper's repository.
- SQLite is packaged into the final JAR. No database server, resource pack or client mod is required.

The API version is pinned in `pom.xml`: `26.3.build.277-stable`. Check compatibility and rerun tests before updating Paper.

## Build

```sh
java -version
mvn -version
mvn clean verify
```

The final artifact is `target/LockPlugin.jar`. Run `mvn test` for tests only. In IntelliJ IDEA, import the Maven project and select SDK 25.

## Install

1. Stop the server.
2. Copy the JAR into `plugins/` and start the server.
3. Look for `LockPlugin enabled` and the installed lock count in the console.
4. Join as an administrator and run `/lockplugin give lock`.
5. Execute the [acceptance checklist](testing.md).

## Upgrades and backups

Stop the server before replacing the JAR or copying data. Back up the entire `plugins/LockPlugin/` directory and the worlds together: SQLite links world coordinates to keys stored in inventories and chunks. Do not delete `locks.db` unless you intend to revoke all bindings. During operation, WAL mode also uses `locks.db-wal` and `locks.db-shm`; copying only the main database file is not a safe live backup.

Avoid the server-wide `/reload` command; restart instead.
