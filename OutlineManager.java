package com.example.veinmine;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Outline bercahaya di blok yang akan ikut pecah. Hanya terlihat oleh pemain
 * yang sedang mengarahkan kursor ke ore / pohon dengan tool yang tepat.
 */
public final class OutlineManager implements Listener {

    /** Sedikit lebih besar dari 1 blok supaya tidak z-fighting dengan blok aslinya. */
    private static final Transformation SHELL = new Transformation(
            new Vector3f(-0.005f, -0.005f, -0.005f),
            new AxisAngle4f(0f, 0f, 0f, 1f),
            new Vector3f(1.01f, 1.01f, 1.01f),
            new AxisAngle4f(0f, 0f, 0f, 1f));

    private record State(Block origin, Material tool, List<BlockDisplay> displays) {}

    private final VeinMinePlugin plugin;
    private final MineListener listener;
    private final Map<UUID, State> states = new HashMap<>();
    private BukkitTask task;

    public OutlineManager(VeinMinePlugin plugin, MineListener listener) {
        this.plugin = plugin;
        this.listener = listener;
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        long interval = Math.max(1, plugin.getConfig().getLong("outline.update-ticks", 4));
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, interval);
    }

    public void stop() {
        if (task != null) task.cancel();
        clearAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer().getUniqueId());
    }

    private void tick() {
        FileConfiguration cfg = plugin.getConfig();
        boolean enabled = cfg.getBoolean("outline.enabled", true);
        int range = Math.max(1, cfg.getInt("outline.range", 6));

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (!enabled) {
                clear(id);
                continue;
            }

            Block target = player.getTargetBlockExact(range);
            if (target == null) {
                clear(id);
                continue;
            }

            Material heldTool = player.getInventory().getItemInMainHand().getType();
            State state = states.get(id);
            // Target & tool sama seperti tick sebelumnya: tidak perlu hitung ulang.
            if (state != null && state.origin().equals(target)
                    && state.tool() == heldTool && plugin.isEnabledFor(player)) {
                continue;
            }

            List<Block> group = listener.group(player, target);
            clear(id);
            if (!group.isEmpty()) {
                show(player, target, heldTool, group);
            }
        }
    }

    private void show(Player player, Block origin, Material tool, List<Block> group) {
        FileConfiguration cfg = plugin.getConfig();
        Material material = Material.matchMaterial(cfg.getString("outline.block", "GLASS"));
        if (material == null || !material.isBlock()) material = Material.GLASS;
        BlockData data = Bukkit.createBlockData(material);
        Color color = parseColor(cfg.getString("outline.color", "#FFFF55"));

        List<Block> all = new ArrayList<>(group.size() + 1);
        all.add(origin);
        all.addAll(group);

        List<BlockDisplay> displays = new ArrayList<>(all.size());
        for (Block block : all) {
            Location location = block.getLocation();
            BlockDisplay display = block.getWorld().spawn(location, BlockDisplay.class, d -> {
                d.setVisibleByDefault(false);
                d.setPersistent(false);
                d.setBlock(data);
                d.setGlowing(true);
                if (color != null) d.setGlowColorOverride(color);
                d.setTransformation(SHELL);
            });
            player.showEntity(plugin, display);
            displays.add(display);
        }
        states.put(player.getUniqueId(), new State(origin, tool, displays));
    }

    private void clear(UUID id) {
        State state = states.remove(id);
        if (state == null) return;
        for (BlockDisplay display : state.displays()) {
            display.remove();
        }
    }

    private void clearAll() {
        for (UUID id : new ArrayList<>(states.keySet())) {
            clear(id);
        }
    }

    private static Color parseColor(String hex) {
        if (hex == null) return null;
        try {
            return Color.fromRGB(Integer.parseInt(hex.replace("#", ""), 16));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
