package ru.stfg.lockplugin.model;

import java.util.*;

public record LockRecord(UUID id, UUID owner, boolean publicBinding, UUID binding,
                         String keyName, boolean locked, Map<BlockPos, String> blocks,
                         Set<BlockPos> supports) {
    public LockRecord {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        blocks = Map.copyOf(blocks);
        supports = Set.copyOf(supports);
        if (blocks.isEmpty() || (binding == null && (locked || keyName != null))
                || (binding != null && keyName == null)) {
            throw new IllegalArgumentException("Invalid lock state");
        }
    }

    public boolean canBind(UUID player) {
        return binding == null && (publicBinding || owner.equals(player));
    }

    public LockRecord bind(UUID player, String name) {
        if (!canBind(player)) throw new IllegalStateException("Binding not permitted");
        return new LockRecord(id, publicBinding ? player : owner, false, UUID.randomUUID(),
                name, false, blocks, supports);
    }

    public LockRecord resetBinding() {
        return new LockRecord(id, owner, true, null, null, false, blocks, supports);
    }

    public LockRecord withLocked(boolean value) {
        return new LockRecord(id, owner, publicBinding, binding, keyName, value, blocks, supports);
    }

    public boolean accepts(KeyRef key) {
        return binding != null && key != null && binding.equals(key.binding());
    }

    public KeyRef key() {
        if (binding == null) throw new IllegalStateException("Not bound");
        return new KeyRef(binding, keyName);
    }
}
