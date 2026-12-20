[← README](../../README_EN.md) · [Русский](../ru/permissions.md)

# Access and permissions

The single administrator permission is `lockplugin.admin` (default: OP). It grants commands and permission to break locked blocks. Since 1.0.1, ordinary right-click requires a key even for OP: use `/lockplugin open`, `unlock`, or a master key for deliberate bypass.

| Action | Ordinary player | Owner | Admin |
|---|:---:|:---:|:---:|
| Install a lock | Yes | Yes | Yes |
| Bind a private unbound lock | No | Yes | Only if owner |
| Bind a public unbound lock | Yes | Yes | Yes |
| Use a matching key or master key | Yes | Yes | Yes |
| Ordinary right-click on a locked block without a key | No | No | No |
| Force open using a command | No | No | Yes |
| Break an unlocked block | Yes | Yes | Yes |
| Break a locked block or its door support | No | Yes | Yes |

The master key is a physical item, not a permission. Ownership is based on player UUID; handing over a key does not transfer lock ownership. Ordinary players do not gain permission to break every locked block just because no region plugin is installed.

A future territory plugin is not integrated yet. The extension point is `LockService.mayBreak`. Its implementation must check for a real region and an explicit break grant, not simply the absence of a denial. LockPlugin does not override existing cancellation by other gameplay plugins.
