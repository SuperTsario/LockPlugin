[← README](../../README_EN.md) · [Русский](../ru/commands.md)

# Administrative commands

The root command is `/lockplugin`, with no aliases. All subcommands require `lockplugin.admin`. Except for logs, they are player-only; block commands use the targeted block.

| Command | Action |
|---|---|
| `/lockplugin give masterkey` | Give yourself a master key |
| `/lockplugin give lock` | Give yourself a blank lock |
| `/lockplugin give key` | Give yourself a blank key |
| `/lockplugin open` | Physically open the targeted door/trapdoor or container screen without changing lock state |
| `/lockplugin key get` | Give yourself an additional original key for the active binding |
| `/lockplugin key remove` | Revoke the binding; unlock the group and invalidate previous keys |
| `/lockplugin lock set` | Install an unbound lock on the targeted block/group without consuming an item |
| `/lockplugin lock remove` | Remove the entire group's lock without dropping an item; revoke prior keys |
| `/lockplugin unlock` | Force a bound lock to be unlocked |
| `/lockplugin block` | Force a bound lock to be locked and close doors/trapdoors/container screens |
| `/lockplugin logs 25` | Show up to 25 recent lines (max 1000) |

## Special states

After `key remove` or `lock set`, anyone may bind the first key; that player becomes the owner of the pair. For ordinary lock installation, the installer has exclusive binding rights.

`key get` intentionally creates an extra original that can be copied; it is an administrative exception. `open` allows physical opening without removing the lock; for a double door it opens only the targeted door. A locked container is accessible to the admin only in the view opened by that command; closing the view revokes the grant. A force-opened door remains physically open until re-locking, a state change or restart.

The console can run `logs`. Give commands return the item to the administrator's inventory; overflow drops nearby.
