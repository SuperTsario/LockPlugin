package ru.stfg.lockplugin.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.stfg.lockplugin.model.*;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class LockStoreTest {
    @TempDir Path directory;

    @Test void restartAndRevoke() throws Exception {
        Class.forName("org.sqlite.JDBC");
        Path file = directory.resolve("locks.db");
        UUID owner = UUID.randomUUID();
        BlockPos block = new BlockPos(UUID.randomUUID(), 10, 64, 0);
        LockRecord bound = new LockRecord(UUID.randomUUID(), owner, false, null, null, false,
                Map.of(block, "BARREL"), Set.of(block.below())).bind(owner, "House").withLocked(true);
        try (LockStore store = new LockStore(file)) {
            store.save(bound);
            assertTrue(store.active(bound.binding()));
            assertEquals(bound, store.at(block));
        }
        try (LockStore store = new LockStore(file)) {
            assertEquals(bound, store.at(block));
            assertEquals(List.of(bound), store.supporting(block.below()));
            store.save(bound.resetBinding());
            assertFalse(store.active(bound.binding()));
            assertFalse(store.at(block).locked());
            store.remove(store.at(block));
            assertNull(store.at(block));
        }
        try (LockStore store = new LockStore(file)) {
            assertTrue(store.all().isEmpty());
        }
    }
}
