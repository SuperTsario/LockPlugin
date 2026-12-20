package ru.stfg.lockplugin.gameplay;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Powerable;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.inventory.Inventory;
import ru.stfg.lockplugin.model.BlockPos;

import java.util.*;

public final class BlockGroups {
    private BlockGroups() {}

    public static BlockPos pos(Block block) {
        return new BlockPos(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }

    public static Block loaded(BlockPos pos) {
        World world = Bukkit.getWorld(pos.world());
        if (world == null || !world.isChunkLoaded(pos.chunkX(), pos.chunkZ())) return null;
        return world.getBlockAt(pos.x(), pos.y(), pos.z());
    }

    // Oxidation and waxing must not invalidate a copper lock.
    public static String kind(Block block) {
        String name = block.getType().name();
        if (name.contains("COPPER")) {
            name = name.replace("WAXED_", "").replace("EXPOSED_", "")
                    .replace("WEATHERED_", "").replace("OXIDIZED_", "");
        }
        BlockData data = block.getBlockData();
        if (data instanceof Door door && block.getType() != Material.IRON_DOOR) {
            return name + ":" + door.getHalf() + ":" + door.getFacing() + ":" + door.getHinge();
        }
        if (data instanceof TrapDoor && block.getType() != Material.IRON_TRAPDOOR) return name;
        if (data instanceof Chest chest) return name + ":" + chest.getType() + ":" + chest.getFacing();
        if (block.getType() == Material.BARREL || name.endsWith("SHULKER_BOX")) return name;
        return null;
    }

    public record Group(Map<BlockPos, String> blocks, Set<BlockPos> supports) {}

    public static Group find(Block block) {
        if (kind(block) == null) return null;
        Map<BlockPos, String> members = new LinkedHashMap<>();
        Set<BlockPos> supports = new LinkedHashSet<>();
        BlockData data = block.getBlockData();
        if (data instanceof Door door) {
            Block bottom = door.getHalf() == Bisected.Half.TOP ? block.getRelative(BlockFace.DOWN) : block;
            if (!addDoor(bottom, members, supports)) return null;
            Door lower = (Door) bottom.getBlockData();
            BlockFace side = lower.getHinge() == Door.Hinge.LEFT ? right(lower.getFacing()) : left(lower.getFacing());
            Block other = loaded(pos(bottom.getRelative(side)));
            if (other != null && other.getBlockData() instanceof Door candidate
                    && candidate.getHalf() == Bisected.Half.BOTTOM
                    && kind(other) != null
                    && candidate.getFacing() == lower.getFacing() && candidate.getHinge() != lower.getHinge()) {
                addDoor(other, members, supports);
            }
        } else if (data instanceof Chest chest) {
            members.put(pos(block), kind(block));
            if (chest.getType() != Chest.Type.SINGLE) {
                Block other = otherChest(block, chest);
                if (other == null || !(other.getBlockData() instanceof Chest pair)
                        || pair.getType() == Chest.Type.SINGLE || pair.getType() == chest.getType()
                        || pair.getFacing() != chest.getFacing() || other.getType() != block.getType()) return null;
                members.put(pos(other), kind(other));
            }
        } else members.put(pos(block), kind(block));
        return new Group(Map.copyOf(members), Set.copyOf(supports));
    }

    private static String baseDoor(Block block) { return kind(block).split(":", 2)[0]; }

    private static boolean addDoor(Block bottom, Map<BlockPos, String> members, Set<BlockPos> supports) {
        Block top = bottom.getRelative(BlockFace.UP);
        if (!(bottom.getBlockData() instanceof Door lower) || !(top.getBlockData() instanceof Door upper)
                || lower.getHalf() != Bisected.Half.BOTTOM || upper.getHalf() != Bisected.Half.TOP
                || kind(bottom) == null || kind(top) == null || !baseDoor(bottom).equals(baseDoor(top))
                || lower.getFacing() != upper.getFacing() || lower.getHinge() != upper.getHinge()) return false;
        members.put(pos(bottom), kind(bottom)); members.put(pos(top), kind(top)); supports.add(pos(bottom).below());
        return true;
    }

    public static Block otherChest(Block block, Chest chest) {
        if (chest.getType() == Chest.Type.SINGLE) return null;
        // Minecraft's LEFT half is connected in the clockwise direction.
        BlockFace side = chest.getType() == Chest.Type.LEFT ? right(chest.getFacing()) : left(chest.getFacing());
        BlockPos origin = pos(block);
        return loaded(new BlockPos(origin.world(), origin.x() + side.getModX(), origin.y(), origin.z() + side.getModZ()));
    }

    public static BlockFace right(BlockFace face) {
        return switch (face) {
            case NORTH -> BlockFace.EAST; case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST; case WEST -> BlockFace.NORTH;
            default -> throw new IllegalArgumentException("Not horizontal");
        };
    }
    public static BlockFace left(BlockFace face) { return right(face).getOppositeFace(); }

    /**
     * The DB contains the full original geometry. Compare its material family separately:
     * shape/hinge/facing changes and temporary half-state differences must not revoke a key.
     * This also reads 1.0.0 records without a database migration.
     */
    public static boolean sameMaterial(String recorded, String actual) {
        return recorded != null && actual != null
                && recorded.split(":", 2)[0].equals(actual.split(":", 2)[0]);
    }

    /** Vertical door counterpart or physically connected chest half, never an arbitrary neighbor. */
    public static Block counterpart(Block block) {
        BlockData data = block.getBlockData();
        Block other;
        if (data instanceof Door door) {
            other = block.getRelative(door.getHalf() == Bisected.Half.TOP ? BlockFace.DOWN : BlockFace.UP);
            if (!(other.getBlockData() instanceof Door pair) || pair.getHalf() == door.getHalf()) return null;
        } else if (data instanceof Chest chest) {
            other = otherChest(block, chest);
            if (other == null || !(other.getBlockData() instanceof Chest pair)
                    || pair.getType() == Chest.Type.SINGLE || pair.getType() == chest.getType()
                    || pair.getFacing() != chest.getFacing()) return null;
        } else return null;
        return sameMaterial(kind(block), kind(other)) ? other : null;
    }

    public static Block doorRoot(Block block) {
        return block.getBlockData() instanceof Door door && door.getHalf() == Bisected.Half.TOP
                ? block.getRelative(BlockFace.DOWN) : block;
    }

    /**
     * Synchronize both halves from the lower half's geometry. Take both snapshots before
     * either write, then send each changed block state to the world without physics.
     * Never disable vanilla physics globally: it normally maintains the pair.
     */
    public static boolean setDoor(Block bottom, boolean open, boolean clearPower) {
        Block top = bottom.getRelative(BlockFace.UP);
        if (!(bottom.getBlockData() instanceof Door lower) || !(top.getBlockData() instanceof Door upper)
                || !sameMaterial(kind(bottom), kind(top))) return false;
        boolean powered = !clearPower && lower.isPowered();
        boolean lowerChanged = lower.getHalf() != Bisected.Half.BOTTOM || lower.isOpen() != open
                || lower.isPowered() != powered;
        boolean upperChanged = upper.getHalf() != Bisected.Half.TOP || upper.isOpen() != open
                || upper.isPowered() != powered || upper.getFacing() != lower.getFacing()
                || upper.getHinge() != lower.getHinge();
        lower.setHalf(Bisected.Half.BOTTOM);
        upper.setHalf(Bisected.Half.TOP);
        upper.setFacing(lower.getFacing());
        upper.setHinge(lower.getHinge());
        lower.setOpen(open);
        upper.setOpen(open);
        lower.setPowered(powered);
        upper.setPowered(powered);
        if (lowerChanged) bottom.setBlockData(lower, false);
        if (upperChanged) top.setBlockData(upper, false);
        return true;
    }

    /** Caller may pass either door half. Trapdoors are one-block openables. */
    public static boolean setOpen(Block block, boolean open, boolean clearPower) {
        if (block.getBlockData() instanceof Door) return setDoor(doorRoot(block), open, clearPower);
        if (!(block.getBlockData() instanceof Openable data)) return false;
        boolean changed = data.isOpen() != open;
        data.setOpen(open);
        if (clearPower && data instanceof Powerable power && power.isPowered()) {
            power.setPowered(false);
            changed = true;
        }
        if (changed) block.setBlockData(data, false);
        return true;
    }

    public static Set<BlockPos> inventoryPositions(Inventory inventory) {
        Set<BlockPos> result = new HashSet<>();
        var holder = inventory.getHolder(false);
        if (holder instanceof DoubleChest doubleChest) {
            if (doubleChest.getLeftSide(false) instanceof BlockState left && left.isPlaced()) result.add(pos(left.getBlock()));
            if (doubleChest.getRightSide(false) instanceof BlockState right && right.isPlaced()) result.add(pos(right.getBlock()));
        } else if (holder instanceof BlockState state && state.isPlaced()) {
            // Hopper/furnace/etc. holders cannot themselves have LockPlugin locks.
            if (holder instanceof org.bukkit.block.Chest || holder instanceof Barrel || holder instanceof ShulkerBox) {
                result.add(pos(state.getBlock()));
            }
            return result;
        }
        // Some custom/Paper container wrappers expose a location but not a BlockState holder.
        if (result.isEmpty() && switch (inventory.getType()) {
            case CHEST, BARREL, SHULKER_BOX -> true;
            default -> false;
        }) {
            Location location = inventory.getLocation();
            if (location != null && location.getWorld() != null) {
                result.add(new BlockPos(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ()));
            }
        }
        return result;
    }
}
