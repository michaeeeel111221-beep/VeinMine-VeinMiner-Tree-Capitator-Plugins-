package com.example.veinmine;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

public final class MineListener implements Listener {

    /** Ore dan varian deepslate-nya dianggap satu vein. */
    private static final List<Tag<Material>> ORE_FAMILIES = List.of(
            Tag.COAL_ORES, Tag.IRON_ORES, Tag.COPPER_ORES, Tag.GOLD_ORES,
            Tag.REDSTONE_ORES, Tag.LAPIS_ORES, Tag.DIAMOND_ORES, Tag.EMERALD_ORES);

    private static final Set<Material> OTHER_ORES = EnumSet.of(
            Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE, Material.ANCIENT_DEBRIS);

    private static final BlockFace[] FACES = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final VeinMinePlugin plugin;

    public MineListener(VeinMinePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        List<Block> group = group(player, event.getBlock());
        if (group.isEmpty()) return;
        breakAll(player, player.getInventory().getItemInMainHand(), group);
    }

    /**
     * Blok yang ikut pecah selain {@code origin} kalau pemain memecahkannya sekarang.
     * Kosong kalau fitur tidak berlaku (bukan ore/pohon, tool salah, dimatikan, dll).
     * Dipakai juga oleh outline.
     */
    public List<Block> group(Player player, Block origin) {
        if (player.getGameMode() != GameMode.SURVIVAL) return List.of();
        if (!player.hasPermission("veinmine.use")) return List.of();
        if (!plugin.isEnabledFor(player)) return List.of();
        if (plugin.getConfig().getBoolean("require-sneak", false) && !player.isSneaking()) {
            return List.of();
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        Material type = origin.getType();

        if (isVeinBlock(type)
                && plugin.getConfig().getBoolean("vein-miner.enabled", true)
                && Tag.ITEMS_PICKAXES.isTagged(tool.getType())
                && origin.isPreferredTool(tool)) {
            int max = plugin.getConfig().getInt("vein-miner.max-blocks", 64);
            return collect(origin, b -> sameVein(b.getType(), type), max);
        }

        if (isChoppableLog(type)
                && plugin.getConfig().getBoolean("tree-capitator.enabled", true)
                && Tag.ITEMS_AXES.isTagged(tool.getType())) {
            int max = plugin.getConfig().getInt("tree-capitator.max-blocks", 128);
            List<Block> logs = collect(origin, b -> b.getType() == type, max);
            if (logs.isEmpty()) return List.of();
            if (plugin.getConfig().getBoolean("tree-capitator.natural-trees-only", true)
                    && !isNaturalTree(origin, logs)) {
                return List.of();
            }
            return logs;
        }

        return List.of();
    }

    // ---------------------------------------------------------------- ore

    private static boolean isVeinBlock(Material m) {
        if (OTHER_ORES.contains(m)) return true;
        for (Tag<Material> family : ORE_FAMILIES) {
            if (family.isTagged(m)) return true;
        }
        return false;
    }

    private static boolean sameVein(Material a, Material b) {
        if (a == b) return true;
        for (Tag<Material> family : ORE_FAMILIES) {
            if (family.isTagged(a) && family.isTagged(b)) return true;
        }
        return false;
    }

    // --------------------------------------------------------------- tree

    /** Hanya log asli (bukan stripped / wood block) supaya bangunan pemain aman. */
    private static boolean isChoppableLog(Material m) {
        if (!Tag.LOGS.isTagged(m)) return false;
        String name = m.name();
        if (name.startsWith("STRIPPED_")) return false;
        return name.endsWith("_LOG") || name.endsWith("_STEM");
    }

    private boolean isNaturalTree(Block origin, List<Block> logs) {
        if (hasNaturalLeafNearby(origin)) return true;
        for (Block log : logs) {
            if (hasNaturalLeafNearby(log)) return true;
        }
        return false;
    }

    private static boolean hasNaturalLeafNearby(Block block) {
        for (BlockFace face : FACES) {
            Block near = block.getRelative(face);
            Material m = near.getType();
            if (Tag.LEAVES.isTagged(m)) {
                if (near.getBlockData() instanceof Leaves leaves && !leaves.isPersistent()) {
                    return true;
                }
            } else if (m == Material.NETHER_WART_BLOCK
                    || m == Material.WARPED_WART_BLOCK
                    || m == Material.SHROOMLIGHT) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------- shared

    /**
     * Cari blok yang bersambung (termasuk diagonal) dari origin.
     * Hasil TIDAK berisi origin, karena origin dipecahkan oleh game sendiri.
     */
    private static List<Block> collect(Block origin, Predicate<Block> matches, int max) {
        List<Block> result = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        seen.add(origin);
        queue.add(origin);

        while (!queue.isEmpty()) {
            Block current = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block next = current.getRelative(dx, dy, dz);
                        if (seen.add(next) && matches.test(next)) {
                            result.add(next);
                            if (result.size() >= max - 1) return result;
                            queue.add(next);
                        }
                    }
                }
            }
        }
        return result;
    }

    /** Pecahkan semua blok, kurangi durability tool, sisakan sedikit supaya tool tidak patah. */
    private void breakAll(Player player, ItemStack tool, List<Block> blocks) {
        ItemMeta meta = tool.getItemMeta();
        int maxDurability = tool.getType().getMaxDurability();
        boolean damageable = meta instanceof Damageable && !meta.isUnbreakable() && maxDurability > 0;
        int unbreaking = tool.getEnchantmentLevel(Enchantment.UNBREAKING);
        int damage = damageable ? ((Damageable) meta).getDamage() : 0;
        int broken = 0;

        for (Block block : blocks) {
            int cost = 0;
            if (damageable && (unbreaking == 0
                    || ThreadLocalRandom.current().nextInt(unbreaking + 1) == 0)) {
                cost = 1;
            }
            // Sisakan durability untuk pecahan blok asli dari game.
            if (damageable && damage + cost > maxDurability - 3) break;

            if (block.breakNaturally(tool)) {
                damage += cost;
                broken++;
            }
        }

        if (damageable && broken > 0) {
            ((Damageable) meta).setDamage(damage);
            tool.setItemMeta(meta);
        }

        if (broken > 0) {
            double perBlock = plugin.getConfig().getDouble("extra-exhaustion-per-block", 0.005);
            player.setExhaustion(player.getExhaustion() + (float) (perBlock * broken));
        }
    }
}
