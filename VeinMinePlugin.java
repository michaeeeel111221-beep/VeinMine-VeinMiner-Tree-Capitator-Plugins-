package com.example.veinmine;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class VeinMinePlugin extends JavaPlugin implements CommandExecutor {

    private NamespacedKey disabledKey;
    private OutlineManager outline;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        disabledKey = new NamespacedKey(this, "disabled");

        MineListener listener = new MineListener(this);
        getServer().getPluginManager().registerEvents(listener, this);

        outline = new OutlineManager(this, listener);
        outline.start();

        PluginCommand command = getCommand("veinmine");
        if (command != null) {
            command.setExecutor(this);
        }
    }

    @Override
    public void onDisable() {
        if (outline != null) {
            outline.stop();
        }
    }

    /** Apakah pemain ini sedang mengaktifkan fiturnya (default: aktif). */
    public boolean isEnabledFor(Player player) {
        return !player.getPersistentDataContainer().has(disabledKey, PersistentDataType.BYTE);
    }

    private void send(CommandSender target, String path) {
        String raw = getConfig().getString("messages." + path, path);
        target.sendMessage(MiniMessage.miniMessage().deserialize(raw));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("veinmine.reload")) {
                send(sender, "no-permission");
                return true;
            }
            reloadConfig();
            send(sender, "reloaded");
            return true;
        }

        if (!(sender instanceof Player player)) {
            send(sender, "player-only");
            return true;
        }

        PersistentDataContainer data = player.getPersistentDataContainer();
        if (data.has(disabledKey, PersistentDataType.BYTE)) {
            data.remove(disabledKey);
            send(player, "enabled");
        } else {
            data.set(disabledKey, PersistentDataType.BYTE, (byte) 1);
            send(player, "disabled");
        }
        return true;
    }
}
