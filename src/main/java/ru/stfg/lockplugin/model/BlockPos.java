package ru.stfg.lockplugin.model;

import java.util.UUID;

/** A world identity plus integer coordinates; no live Bukkit objects are retained. */
public record BlockPos(UUID world, int x, int y, int z) {
    public BlockPos below() { return new BlockPos(world, x, y - 1, z); }
    public int chunkX() { return x >> 4; }
    public int chunkZ() { return z >> 4; }
}
