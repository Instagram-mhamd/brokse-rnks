package dev.abdulrahman.networkranks.paper;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public final class RanksGui implements Listener {

    private static final class MenuHolder implements InventoryHolder {
        private final Map<Integer, Runnable> actions = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    private static final class AnvilSession {
        private final String rankId;
        private String lastInput = "";

        private AnvilSession(String rankId) {
            this.rankId = rankId;
        }
    }

    private final NetworkRanksPlugin plugin;
    private final Map<UUID, AnvilSession> anvilSessions = new HashMap<>();

    public RanksGui(NetworkRanksPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        MenuHolder holder = new MenuHolder();
        Inventory inv = Bukkit.createInventory(holder, 36, NetworkRanksPlugin.color("&3&lرتب الشبكة &8| &fRanks"));
        holder.setInventory(inv);

        ItemStack darkPane = glass(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack cyanPane = glass(Material.CYAN_STAINED_GLASS_PANE);
        for (int i = 0; i < 36; i++) {
            inv.setItem(i, (i < 9 || i >= 27) ? cyanPane : darkPane);
        }

        RankService.Rank current = plugin.getRankService().getRank(player.getUniqueId());
        boolean canManage = plugin.canManageRanks(player);
        List<RankService.Rank> ranks = new ArrayList<>(plugin.getRankService().getAllRanks());

        int[] defaultSlots = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};
        Enchantment glint = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("unbreaking"));

        for (int idx = 0; idx < ranks.size() && idx < defaultSlots.length; idx++) {
            RankService.Rank r = ranks.get(idx);
            int slot = defaultSlots[idx];
            boolean owned = r.getId().equalsIgnoreCase(current.getId());

            ItemStack item = new ItemStack(r.getMaterial());
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(NetworkRanksPlugin.color(r.getDisplayName() + (owned ? " &a✔" : "")));
                List<String> lore = new ArrayList<>();
                lore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
                lore.add("&7الشكل: " + r.getPillPrefix() + r.getTabColor() + player.getName());
                lore.add("&7الأولوية: &f" + r.getWeight());
                lore.add("&7الصلاحيات: &b" + r.getPermissions().size());
                lore.add(owned ? "&a● هذه رتبتك الحالية" : "&7○ غير مفعلة لديك");
                if (canManage) {
                    lore.add("");
                    lore.add("&e&l⚡ &fاضغط لفتح السندان ومنح الرتبة للاعب");
                    lore.add("&7سيتم مزامنة الرتبة تلقائياً عبر البروكسي");
                }
                lore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
                meta.lore(NetworkRanksPlugin.colorList(lore));
                if (owned && glint != null) {
                    meta.addEnchant(glint, 1, true);
                    meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                }
                item.setItemMeta(meta);
            }

            inv.setItem(slot, item);
            if (canManage) {
                holder.actions.put(slot, () -> openGrantAnvil(player, r));
            }
        }

        ItemStack close = new ItemStack(Material.BARRIER);
        ItemMeta closeMeta = close.getItemMeta();
        if (closeMeta != null) {
            closeMeta.displayName(NetworkRanksPlugin.color("&cإغلاق"));
            close.setItemMeta(closeMeta);
        }
        inv.setItem(31, close);
        holder.actions.put(31, player::closeInventory);

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    @SuppressWarnings("deprecation")
    private void openGrantAnvil(Player admin, RankService.Rank rank) {
        if (!plugin.canManageRanks(admin)) {
            admin.sendMessage(NetworkRanksPlugin.color(plugin.prefix() + "&cهذه الميزة للأونر والأوبي فقط."));
            return;
        }
        admin.closeInventory();
        InventoryView view = admin.openAnvil(null, true);
        if (view == null) {
            admin.sendMessage(NetworkRanksPlugin.color(plugin.prefix() + "&eاستخدم: &f/setrank <اللاعب> " + rank.getId()));
            return;
        }

        view.setTitle(NetworkRanksPlugin.legacySection("&3منح رتبة " + rank.getDisplayName()));
        if (view.getTopInventory() instanceof AnvilInventory anvil) {
            anvil.setRepairCost(0);
            ItemStack prompt = new ItemStack(Material.NAME_TAG);
            ItemMeta meta = prompt.getItemMeta();
            if (meta != null) {
                meta.displayName(NetworkRanksPlugin.color("&fاكتب اسم اللاعب"));
                meta.lore(NetworkRanksPlugin.colorList(List.of(
                        "&7الرتبة المختارة: " + rank.getDisplayName(),
                        "&aاضغط على النتيجة في اليمين للتأكيد"
                )));
                prompt.setItemMeta(meta);
            }
            anvil.setItem(0, prompt);
        }
        anvilSessions.put(admin.getUniqueId(), new AnvilSession(rank.getId()));
    }

    @SuppressWarnings("deprecation")
    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player player)) return;
        AnvilSession session = anvilSessions.get(player.getUniqueId());
        if (session == null) return;

        AnvilInventory anvil = event.getInventory();
        anvil.setRepairCost(0);
        String text = anvil.getRenameText();
        if (text != null) {
            session.lastInput = text.trim();
        }

        String displayTarget = session.lastInput.isEmpty() ? "..." : session.lastInput;
        ItemStack confirm = new ItemStack(Material.EMERALD);
        ItemMeta meta = confirm.getItemMeta();
        if (meta != null) {
            meta.displayName(NetworkRanksPlugin.color("&a✔ تأكيد منح &f" + displayTarget));
            meta.lore(NetworkRanksPlugin.colorList(List.of(
                    "&7الرتبة: &b" + session.rankId,
                    "&eاضغط هنا للتنفيذ الفوري"
            )));
            confirm.setItemMeta(meta);
        }
        event.setResult(confirm);
    }

    @SuppressWarnings("deprecation")
    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof MenuHolder holder) {
            event.setCancelled(true);
            if (event.getClickedInventory() != top) return;
            Runnable action = holder.actions.get(event.getRawSlot());
            if (action != null) {
                action.run();
            }
            return;
        }

        AnvilSession session = anvilSessions.get(player.getUniqueId());
        if (session != null && top instanceof AnvilInventory anvil) {
            event.setCancelled(true);
            if (event.getRawSlot() != 2) return;

            String typed = session.lastInput;
            if ((typed == null || typed.isBlank()) && anvil.getRenameText() != null) {
                typed = anvil.getRenameText().trim();
            }
            String cleanName = typed == null ? "" : typed.trim();
            if (cleanName.isEmpty() || cleanName.equalsIgnoreCase("اكتب اسم اللاعب")) {
                player.sendMessage(NetworkRanksPlugin.color(plugin.prefix() + "&cيرجى كتابة اسم اللاعب أولاً."));
                return;
            }

            anvil.clear();
            anvilSessions.remove(player.getUniqueId());
            player.closeInventory();

            OfflinePlayer target = plugin.getRankService().findPlayerByName(cleanName);
            if (target == null) {
                player.sendMessage(NetworkRanksPlugin.color(plugin.prefix() + "&cلم يتم العثور على اللاعب: &f" + cleanName));
                return;
            }

            RankService.Rank rank = plugin.getRankService().getRankByName(session.rankId);
            if (rank == null) return;

            plugin.getRankService().setRank(target.getUniqueId(), rank.getId());
            String resolvedName = target.getName() != null ? target.getName() : cleanName;
            player.sendMessage(NetworkRanksPlugin.color(plugin.prefix() + "&aتم منح رتبة " + rank.getDisplayName() + " &aللاعب &f" + resolvedName + " &aومزامنتها مع الشبكة."));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);

            Player onlineTarget = Bukkit.getPlayer(target.getUniqueId());
            if (onlineTarget != null && onlineTarget.isOnline() && !onlineTarget.getUniqueId().equals(player.getUniqueId())) {
                onlineTarget.sendMessage(NetworkRanksPlugin.color(plugin.prefix() + "&aتمت ترقيتك إلى رتبة " + rank.getDisplayName() + "&a!"));
            }

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) open(player);
            }, 2L);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (anvilSessions.containsKey(player.getUniqueId()) && event.getInventory() instanceof AnvilInventory anvil) {
            anvil.clear();
            anvilSessions.remove(player.getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        anvilSessions.remove(event.getPlayer().getUniqueId());
    }

    private ItemStack glass(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(NetworkRanksPlugin.color(" "));
            pane.setItemMeta(meta);
        }
        return pane;
    }
}
