package ru.stfg.lockplugin.gameplay;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Openable;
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
                    && kind(other) != null && baseDoor(bottom).equals(baseDoor(other))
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

    public static void setOpen(Block block, boolean open) {
        if (block.getBlockData() instanceof Openable data) {
            if (data instanceof Door door) {
                Block bottom = door.getHalf() == Bisected.Half.TOP ? block.getRelative(BlockFace.DOWN) : block;
                for (Block part : List.of(bottom, bottom.getRelative(BlockFace.UP))) {
                    if (part.getBlockData() instanceof Door state && state.isOpen() != open) {
                        state.setOpen(open); part.setBlockData(state, false);
                    }
                }
            } else if (data.isOpen() != open) {
                data.setOpen(open); block.setBlockData(data, false);
            }
        }
    }

    public static Set<BlockPos> inventoryPositions(Inventory inventory) {
        Set<BlockPos> result = new HashSet<>();
        if (inventory.getHolder(false) instanceof DoubleChest doubleChest) {
            if (doubleChest.getLeftSide(false) instanceof BlockState left) result.add(pos(left.getBlock()));
            if (doubleChest.getRightSide(false) instanceof BlockState right) result.add(pos(right.getBlock()));
        } else if (inventory.getHolder(false) instanceof BlockState state && state.isPlaced()) {
            result.add(pos(state.getBlock()));
        }
        return result;
    }
}
