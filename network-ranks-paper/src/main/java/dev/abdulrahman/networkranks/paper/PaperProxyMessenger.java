package dev.abdulrahman.networkranks.paper;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PaperProxyMessenger implements PluginMessageListener {

    public static final String CHANNEL = "netranks:sync";

    private final NetworkRanksPlugin plugin;
    private final Map<UUID, String> pendingPushes = new ConcurrentHashMap<>();

    public PaperProxyMessenger(NetworkRanksPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        var messenger = Bukkit.getMessenger();
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL);
        messenger.registerIncomingPluginChannel(plugin, CHANNEL, this);
    }

    public void unregister() {
        var messenger = Bukkit.getMessenger();
        messenger.unregisterOutgoingPluginChannel(plugin, CHANNEL);
        messenger.unregisterIncomingPluginChannel(plugin, CHANNEL, this);
    }

    public void requestRank(Player player) {
        if (player == null || !player.isOnline()) return;
        flushPending(player);
        byte[] payload = ("GET|" + player.getUniqueId()).getBytes(StandardCharsets.UTF_8);
        player.sendPluginMessage(plugin, CHANNEL, payload);
    }

    public void pushRank(UUID uuid, String rankId) {
        if (uuid == null || rankId == null || rankId.isBlank()) return;
        Player carrier = Bukkit.getPlayer(uuid);
        if (carrier == null || !carrier.isOnline()) {
            carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        }
        if (carrier != null && carrier.isOnline()) {
            byte[] payload = ("SET|" + uuid + "|" + rankId).getBytes(StandardCharsets.UTF_8);
            carrier.sendPluginMessage(plugin, CHANNEL, payload);
        } else {
            pendingPushes.put(uuid, rankId);
        }
    }

    private void flushPending(Player carrier) {
        if (pendingPushes.isEmpty() || carrier == null || !carrier.isOnline()) return;
        for (Map.Entry<UUID, String> entry : pendingPushes.entrySet()) {
            byte[] payload = ("SET|" + entry.getKey() + "|" + entry.getValue()).getBytes(StandardCharsets.UTF_8);
            carrier.sendPluginMessage(plugin, CHANNEL, payload);
            pendingPushes.remove(entry.getKey(), entry.getValue());
        }
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        if (!CHANNEL.equals(channel)) return;
        String raw = new String(message, StandardCharsets.UTF_8);
        String[] parts = raw.split("\\|", 3);
        if (parts.length < 3 || !"SYNC".equals(parts[0].trim())) return;

        try {
            UUID targetUuid = UUID.fromString(parts[1].trim());
            String rankId = parts[2].trim();
            if (!rankId.isEmpty()) {
                plugin.getRankService().applySyncedRank(targetUuid, rankId);
            }
        } catch (IllegalArgumentException ignored) {
        }
    }
}
