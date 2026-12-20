package ru.stfg.lockplugin.model;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class KeyRingTest {
    @Test void twoToNineUniqueBindings() {
        List<KeyRef> keys = new ArrayList<>();
        for (int i = 0; i < 10; i++) keys.add(new KeyRef(UUID.randomUUID(), "Same name"));
        assertEquals(keys.subList(0, 9), KeyRing.combine(keys.subList(0, 2), keys.subList(2, 9)));
        assertThrows(IllegalArgumentException.class, () -> KeyRing.combine(List.of(), keys));
        assertThrows(IllegalArgumentException.class, () -> KeyRing.combine(List.of(), keys.subList(0, 1)));
        assertThrows(IllegalArgumentException.class, () -> KeyRing.combine(keys.subList(0, 2), List.of(keys.getFirst())));
    }
}
