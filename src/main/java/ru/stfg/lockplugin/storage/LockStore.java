package ru.stfg.lockplugin.storage;

import ru.stfg.lockplugin.model.*;

import java.nio.file.Path;
import java.sql.*;
import java.util.*;

/**
 * SQLite is authoritative. The main-thread index is updated only after a successful
 * database transaction, so normal interaction never scans the database or world.
 */
public final class LockStore implements AutoCloseable {
    private final Connection connection;
    private final Map<UUID, LockRecord> records = new LinkedHashMap<>();
    private final Map<BlockPos, UUID> positions = new HashMap<>();
    private final Map<BlockPos, Set<UUID>> supports = new HashMap<>();
    private final Map<UUID, UUID> bindings = new HashMap<>();

    public LockStore(Path path) throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA journal_mode=WAL");
            stmt.execute("PRAGMA synchronous=FULL");
            stmt.execute("PRAGMA foreign_keys=ON");
            stmt.execute("PRAGMA busy_timeout=3000");
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS locks (
                        id TEXT PRIMARY KEY, owner TEXT NOT NULL, public_binding INTEGER NOT NULL,
                        binding TEXT UNIQUE, key_name TEXT, locked INTEGER NOT NULL
                    )
                    """);
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS blocks (
                        lock_id TEXT NOT NULL REFERENCES locks(id) ON DELETE CASCADE,
                        world TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL,
                        kind TEXT NOT NULL, support INTEGER NOT NULL,
                        PRIMARY KEY(lock_id, world, x, y, z, support)
                    )
                    """);
            stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS protected_block ON blocks(world,x,y,z) WHERE support=0");
        }
        load();
    }

    private void load() throws SQLException {
        Map<UUID, Map<BlockPos, String>> parts = new HashMap<>();
        Map<UUID, Set<BlockPos>> foundations = new HashMap<>();
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM blocks")) {
            while (rs.next()) {
                UUID id = UUID.fromString(rs.getString("lock_id"));
                BlockPos pos = new BlockPos(UUID.fromString(rs.getString("world")),
                        rs.getInt("x"), rs.getInt("y"), rs.getInt("z"));
                if (rs.getBoolean("support")) foundations.computeIfAbsent(id, ignored -> new HashSet<>()).add(pos);
                else parts.computeIfAbsent(id, ignored -> new HashMap<>()).put(pos, rs.getString("kind"));
            }
        }
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM locks")) {
            while (rs.next()) {
                UUID id = UUID.fromString(rs.getString("id"));
                String binding = rs.getString("binding");
                index(new LockRecord(id, UUID.fromString(rs.getString("owner")), rs.getBoolean("public_binding"),
                        binding == null ? null : UUID.fromString(binding), rs.getString("key_name"),
                        rs.getBoolean("locked"), parts.getOrDefault(id, Map.of()),
                        foundations.getOrDefault(id, Set.of())));
            }
        }
    }

    public LockRecord get(UUID id) { return records.get(id); }
    public LockRecord at(BlockPos pos) { return records.get(positions.get(pos)); }
    public boolean active(UUID binding) { return binding != null && bindings.containsKey(binding); }
    public List<LockRecord> supporting(BlockPos pos) {
        return supports.getOrDefault(pos, Set.of()).stream().map(records::get).filter(Objects::nonNull).toList();
    }
    public Collection<LockRecord> all() { return Collections.unmodifiableCollection(records.values()); }

    public void save(LockRecord record) throws SQLException {
        LockRecord previous = records.get(record.id());
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO locks(id,owner,public_binding,binding,key_name,locked) VALUES(?,?,?,?,?,?)
                    ON CONFLICT(id) DO UPDATE SET owner=excluded.owner, public_binding=excluded.public_binding,
                    binding=excluded.binding, key_name=excluded.key_name, locked=excluded.locked
                    """)) {
                ps.setString(1, record.id().toString()); ps.setString(2, record.owner().toString());
                ps.setBoolean(3, record.publicBinding());
                ps.setString(4, record.binding() == null ? null : record.binding().toString());
                ps.setString(5, record.keyName()); ps.setBoolean(6, record.locked()); ps.executeUpdate();
            }
            // Group geometry is immutable for an installed lock.
            if (previous == null) {
                try (PreparedStatement ps = connection.prepareStatement("INSERT INTO blocks VALUES(?,?,?,?,?,?,?)")) {
                    for (var e : record.blocks().entrySet()) insertPart(ps, record.id(), e.getKey(), e.getValue(), false);
                    for (BlockPos pos : record.supports()) insertPart(ps, record.id(), pos, "support", true);
                    ps.executeBatch();
                }
            } else if (!previous.blocks().equals(record.blocks()) || !previous.supports().equals(record.supports())) {
                throw new SQLException("Cannot mutate installed group geometry");
            }
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
        if (previous != null) unindex(previous);
        index(record);
    }

    private static void insertPart(PreparedStatement ps, UUID id, BlockPos pos, String kind, boolean support) throws SQLException {
        ps.setString(1, id.toString()); ps.setString(2, pos.world().toString());
        ps.setInt(3, pos.x()); ps.setInt(4, pos.y()); ps.setInt(5, pos.z());
        ps.setString(6, kind); ps.setBoolean(7, support); ps.addBatch();
    }

    public void remove(LockRecord record) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM locks WHERE id=?")) {
            ps.setString(1, record.id().toString());
            ps.executeUpdate();
        }
        unindex(record);
    }

    private void index(LockRecord record) {
        records.put(record.id(), record);
        if (record.binding() != null) bindings.put(record.binding(), record.id());
        for (BlockPos pos : record.blocks().keySet()) positions.put(pos, record.id());
        for (BlockPos pos : record.supports()) supports.computeIfAbsent(pos, ignored -> new HashSet<>()).add(record.id());
    }

    private void unindex(LockRecord record) {
        records.remove(record.id());
        if (record.binding() != null) bindings.remove(record.binding());
        for (BlockPos pos : record.blocks().keySet()) positions.remove(pos, record.id());
        for (BlockPos pos : record.supports()) {
            Set<UUID> ids = supports.get(pos);
            if (ids != null) {
                ids.remove(record.id());
                if (ids.isEmpty()) supports.remove(pos);
            }
        }
    }

    @Override public void close() throws SQLException { connection.close(); }
}
