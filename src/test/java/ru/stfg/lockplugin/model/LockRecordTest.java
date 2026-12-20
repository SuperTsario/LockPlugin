package ru.stfg.lockplugin.model;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class LockRecordTest {
    final UUID owner = UUID.randomUUID();
    final UUID other = UUID.randomUUID();
    final BlockPos block = new BlockPos(UUID.randomUUID(), 1, 64, 2);

    LockRecord initial(boolean publicBinding) {
        return new LockRecord(UUID.randomUUID(), owner, publicBinding, null, null, false, Map.of(block, "BARREL"), Set.of());
    }

    @Test void privateBindingOnlyInstaller() {
        LockRecord initial = initial(false);
        assertFalse(initial.canBind(other));
        assertThrows(IllegalStateException.class, () -> initial.bind(other, "House"));
        LockRecord bound = initial.bind(owner, "House");
        assertFalse(bound.locked());
        assertFalse(bound.canBind(owner));
        assertTrue(bound.accepts(bound.key()));
    }

    @Test void publicBindingTransfersOwnershipAndRevokesOldKey() {
        LockRecord bound = initial(false).bind(owner, "A");
        KeyRef old = bound.key();
        LockRecord reset = bound.withLocked(true).resetBinding();
        assertFalse(reset.locked());
        LockRecord next = reset.bind(other, "A");
        assertEquals(other, next.owner());
        assertEquals(bound.id(), next.id());
        assertNotEquals(old.binding(), next.binding());
        assertFalse(next.accepts(old));
    }

    @Test void unboundCannotBeLocked() {
        assertThrows(IllegalArgumentException.class, () -> initial(false).withLocked(true));
    }
}
