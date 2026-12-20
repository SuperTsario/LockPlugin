package ru.stfg.lockplugin.model;

import java.util.*;

public final class KeyRing {
    public static final int MAX_KEYS = 9;
    private KeyRing() {}

    public static List<KeyRef> combine(Collection<KeyRef> existing, Collection<KeyRef> additions) {
        List<KeyRef> keys = new ArrayList<>(existing);
        keys.addAll(additions);
        if (keys.size() < 2 || keys.size() > MAX_KEYS) {
            throw new IllegalArgumentException("Expected 2–9 keys");
        }
        Set<UUID> seen = new HashSet<>();
        for (KeyRef key : keys) {
            if (!seen.add(key.binding())) throw new IllegalArgumentException("Duplicate binding");
        }
        return List.copyOf(keys);
    }
}
