package ru.stfg.lockplugin.model;

import java.util.Objects;
import java.util.UUID;

public record KeyRef(UUID binding, String name) {
    public KeyRef {
        Objects.requireNonNull(binding);
        Objects.requireNonNull(name);
    }
}
