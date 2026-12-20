[Русский](CHANGELOG.md) · [README](README_EN.md)

# Changelog

## 1.0.1 — protection fix

- Ordinary right-click no longer bypasses locks for OP; intentional admin access remains available via commands and master keys.
- Block use and held-item use are denied independently; inventory open, click and drag have their own guards.
- Removed blanket door-physics cancellation. Both halves are synchronized, including OPEN, POWERED, FACING and HINGE. Current state is sent to the client after denial.
- A coordinate lookup never deletes a lock during a click. Reconciliation requires two consecutive observations of missing or incompatible material.
- Removal checks actual destruction before returning a lock, preventing drops after cancelled breaks.
- Administrative container access is scoped to one view; closing the view revokes it.
- Added regression tests for events, geometry and lock lookup.

SQLite and persistent item metadata remain compatible with 1.0.0. Stop the server and back up `plugins/LockPlugin/` and worlds together before updating. Records already deleted by 1.0.0 cannot be recovered without a backup.

## 1.0.0

Initial test release.
