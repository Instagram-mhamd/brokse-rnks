package dev.abdulrahman.networkranks.paper;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class RankService {

    public static final class Rank {
        private final String id;
        private final int weight;
        private final String displayName;
        private final String pillPrefix;
        private final String tabColor;
        private final Material material;
        private final List<String> permissions;

        public Rank(String id, int weight, String displayName, String pillPrefix,
                    String tabColor, Material material, List<String> permissions) {
            this.id = id;
            this.weight = weight;
            this.displayName = displayName;
            this.pillPrefix = pillPrefix;
            this.tabColor = tabColor;
            this.material = material;
            this.permissions = permissions;
        }

        public String getId() { return id; }
        public int getWeight() { return weight; }
        public String getDisplayName() { return displayName; }
        public String getPillPrefix() { return pillPrefix; }
        public String getTabColor() { return tabColor; }
        public Material getMaterial() { return material; }
        public List<String> getPermissions() { return permissions; }
    }

    private final NetworkRanksPlugin plugin;
    private final Map<String, Rank> ranks = new LinkedHashMap<>();
    private final Map<UUID, String> playerRanks = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    private String defaultRankId = "Member";

    private File cacheFile;
    private FileConfiguration cacheConfig;

    public RankService(NetworkRanksPlugin plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        File ranksFile = new File(plugin.getDataFolder(), "ranks.yml");
        if (!ranksFile.exists()) {
            plugin.saveResource("ranks.yml", false);
        }
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(ranksFile);
        defaultRankId = cfg.getString("default-rank", "Member");

        ranks.clear();
        ConfigurationSection sec = cfg.getConfigurationSection("ranks");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection r = sec.getConfigurationSection(key);
                if (r == null) continue;
                int weight = r.getInt("weight", 1);
                String displayName = r.getString("display-name", "&7" + key);
                String pillPrefix = r.getString("pill-prefix", "&7▌&8&l " + key.toUpperCase(Locale.ROOT) + " &7▐ ");
                String tabColor = r.getString("tab-color", "&7");
                Material mat = Material.matchMaterial(r.getString("material", "IRON_INGOT"));
                if (mat == null) mat = Material.IRON_INGOT;
                List<String> perms = r.getStringList("permissions");
                ranks.put(key.toLowerCase(Locale.ROOT),
                        new Rank(key, weight, displayName, pillPrefix, tabColor, mat, perms));
            }
        }

        cacheFile = new File(plugin.getDataFolder(), "data/ranks-cache.yml");
        if (!cacheFile.exists()) {
            cacheFile.getParentFile().mkdirs();
            try {
                cacheFile.createNewFile();
            } catch (IOException ignored) {
            }
        }
        cacheConfig = YamlConfiguration.loadConfiguration(cacheFile);
        playerRanks.clear();
        ConfigurationSection playersSec = cacheConfig.getConfigurationSection("players");
        if (playersSec != null) {
            for (String uuidStr : playersSec.getKeys(false)) {
                try {
                    playerRanks.put(UUID.fromString(uuidStr), playersSec.getString(uuidStr, defaultRankId));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            applyPermissionsAndVisuals(online);
        }
    }

    public void save() {
        if (cacheConfig == null || cacheFile == null) return;
        cacheConfig.set("players", null);
        for (Map.Entry<UUID, String> entry : playerRanks.entrySet()) {
            cacheConfig.set("players." + entry.getKey(), entry.getValue());
        }
        try {
            cacheConfig.save(cacheFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save ranks-cache.yml: " + e.getMessage());
        }
    }

    public Rank getRank(UUID uuid) {
        String assigned = playerRanks.get(uuid);
        if (assigned != null) {
            Rank r = ranks.get(assigned.toLowerCase(Locale.ROOT));
            if (r != null) return r;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOp()) {
            Rank owner = ranks.get("owner");
            if (owner != null) return owner;
        }
        Rank def = ranks.get(defaultRankId.toLowerCase(Locale.ROOT));
        if (def != null) return def;
        return ranks.values().stream().findFirst()
                .orElse(new Rank("Member", 1, "&7Member", "&7▌&8&l MEMBER &7▐ ", "&7", Material.IRON_INGOT, List.of()));
    }

    public Rank getRankByName(String name) {
        if (name == null) return null;
        return ranks.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<Rank> getAllRanks() {
        List<Rank> list = new ArrayList<>(ranks.values());
        list.sort(Comparator.comparingInt(Rank::getWeight));
        return list;
    }

    public void setRank(UUID uuid, String rankId) {
        Rank r = getRankByName(rankId);
        if (r == null) return;
        playerRanks.put(uuid, r.getId());
        save();
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            applyPermissionsAndVisuals(online);
        }
        if (plugin.getConfig().getBoolean("proxy-sync", true) && plugin.getProxyMessenger() != null) {
            plugin.getProxyMessenger().pushRank(uuid, r.getId());
        }
    }

    public void applySyncedRank(UUID uuid, String rankId) {
        Rank r = getRankByName(rankId);
        if (r == null) return;
        String prev = playerRanks.put(uuid, r.getId());
        if (!r.getId().equalsIgnoreCase(prev)) {
            save();
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            applyPermissionsAndVisuals(online);
        }
    }

    public void applyPermissionsAndVisuals(Player player) {
        if (player == null || !player.isOnline()) return;
        Rank rank = getRank(player.getUniqueId());

        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) {
            try {
                player.removeAttachment(old);
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (!rank.getPermissions().isEmpty()) {
            PermissionAttachment att = player.addAttachment(plugin);
            for (String perm : rank.getPermissions()) {
                if (perm != null && !perm.isBlank()) {
                    att.setPermission(perm.trim(), true);
                }
            }
            attachments.put(player.getUniqueId(), att);
            player.recalculatePermissions();
        }

        if (plugin.getConfig().getBoolean("tablist-format", true)) {
            player.playerListName(NetworkRanksPlugin.color(rank.getPillPrefix() + rank.getTabColor() + player.getName()));
        }
    }

    public void removeAttachment(UUID uuid) {
        PermissionAttachment old = attachments.remove(uuid);
        Player player = Bukkit.getPlayer(uuid);
        if (old != null && player != null) {
            try {
                player.removeAttachment(old);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void clearAllAttachments() {
        for (UUID uuid : new ArrayList<>(attachments.keySet())) {
            removeAttachment(uuid);
        }
    }

    @SuppressWarnings("deprecation")
    public OfflinePlayer findPlayerByName(String name) {
        if (name == null || name.isBlank()) return null;
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        for (OfflinePlayer off : Bukkit.getOfflinePlayers()) {
            if (off.getName() != null && off.getName().equalsIgnoreCase(name)) {
                return off;
            }
        }
        return Bukkit.getOfflinePlayer(name);
    }
}
