package dev.abdulrahman.networkranks.proxy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;

public final class ProxyRankDatabase {

    public static final String CHANNEL = "netranks:sync";

    public record RankPacket(String action, UUID uuid, String rankId) {
    }

    private final Path ranksFile;
    private final Path namesFile;
    private final Properties ranksProps = new Properties();
    private final Properties namesProps = new Properties();

    public ProxyRankDatabase(Path dataDir) {
        this.ranksFile = dataDir.resolve("player-ranks.properties");
        this.namesFile = dataDir.resolve("player-names.properties");
        load();
    }

    public synchronized void load() {
        try {
            Files.createDirectories(ranksFile.getParent());
            if (Files.exists(ranksFile)) {
                try (InputStream in = Files.newInputStream(ranksFile)) {
                    ranksProps.load(in);
                }
            }
            if (Files.exists(namesFile)) {
                try (InputStream in = Files.newInputStream(namesFile)) {
                    namesProps.load(in);
                }
            }
        } catch (IOException ignored) {
        }
    }

    public synchronized void save() {
        try {
            Files.createDirectories(ranksFile.getParent());
            try (OutputStream out = Files.newOutputStream(ranksFile)) {
                ranksProps.store(out, "NetworkRanks Centralized Proxy Storage (UUID -> Rank)");
            }
            try (OutputStream out = Files.newOutputStream(namesFile)) {
                namesProps.store(out, "NetworkRanks Known Player Names (lowercase name -> UUID)");
            }
        } catch (IOException ignored) {
        }
    }

    public synchronized void recordName(UUID uuid, String playerName) {
        if (uuid == null || playerName == null || playerName.isBlank()) return;
        namesProps.setProperty(playerName.trim().toLowerCase(Locale.ROOT), uuid.toString());
        save();
    }

    public synchronized UUID findUuidByName(String playerName) {
        if (playerName == null || playerName.isBlank()) return null;
        String raw = namesProps.getProperty(playerName.trim().toLowerCase(Locale.ROOT));
        if (raw == null) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public synchronized String getRank(UUID uuid) {
        if (uuid == null) return null;
        return ranksProps.getProperty(uuid.toString());
    }

    public synchronized void setRank(UUID uuid, String rankId) {
        if (uuid == null || rankId == null || rankId.isBlank()) return;
        ranksProps.setProperty(uuid.toString(), rankId.trim());
        save();
    }

    public static byte[] encodeSync(UUID uuid, String rankId) {
        return ("SYNC|" + uuid + "|" + rankId).getBytes(StandardCharsets.UTF_8);
    }

    public static RankPacket decode(byte[] data) {
        if (data == null || data.length == 0) return null;
        String raw = new String(data, StandardCharsets.UTF_8);
        String[] parts = raw.split("\\|", 3);
        if (parts.length < 2) return null;
        try {
            UUID uuid = UUID.fromString(parts[1].trim());
            String rankId = parts.length >= 3 ? parts[2].trim() : "";
            return new RankPacket(parts[0].trim(), uuid, rankId);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
