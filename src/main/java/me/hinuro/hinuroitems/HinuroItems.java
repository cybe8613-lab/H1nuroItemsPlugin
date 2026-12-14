
package me.hinuro.hinuroitems;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HinuroItems extends JavaPlugin
        implements Listener, CommandExecutor, TabCompleter {

    private NamespacedKey itemIdKey;
    private File itemsFolder;

    private final Map<String, ItemDefinition> definitions = new LinkedHashMap<>();
    private final Map<UUID, String> editing = new HashMap<>();
    private final Map<UUID, Prompt> prompts = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Integer> selectedActions = new HashMap<>();

    private enum Trigger {
        RIGHT_CLICK, LEFT_CLICK, OFFHAND_SHIFT, SNEAK
    }

    private enum ActionType {
        POTION, SOUND, MESSAGE, TITLE, COMMAND
    }

    private static class ItemAction {
        ActionType type = ActionType.MESSAGE;
        String value = "&aСработало!";
        String extra = "ENTITY_PLAYER_LEVELUP";
        int amplifier = 0;
        int duration = 10;
        float volume = 1f;
        float pitch = 1f;
    }

    private static class ItemDefinition {
        String id;
        Material material = Material.BLAZE_ROD;
        String name = "&eНовый предмет";
        List<String> lore = new ArrayList<>();
        boolean glow;
        int cooldown = 3;
        String headOwner = "";
        String textureBase64 = "";
        EnumSet<Trigger> triggers = EnumSet.of(Trigger.RIGHT_CLICK);
        List<ItemAction> actions = new ArrayList<>();
    }

    private record Prompt(String itemId, String field) {}

    @Override
    public void onEnable() {
        saveDefaultConfig();

        itemIdKey = new NamespacedKey(this, "custom_item_id");

        itemsFolder = new File(getDataFolder(), "items");
        if (!itemsFolder.exists()) {
            itemsFolder.mkdirs();
        }

        loadItems();

        if (getCommand("hi") == null) {
            getLogger().severe("Команда hi отсутствует в plugin.yml!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getCommand("hi").setExecutor(this);
        getCommand("hi").setTabCompleter(this);

        getServer().getPluginManager().registerEvents(this, this);

        getLogger().info("HinuroItems enabled. Loaded: " + definitions.size());
    }

    @Override
    public void onDisable() {
        saveAll();
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&',
                text == null ? "" : text);
    }

    private void msg(CommandSender sender, String message) {
        sender.sendMessage(color(
                getConfig().getString("settings.prefix",
                        "&8[&6HinuroItems&8] &7") + message));
    }

    private int number(Object value, int fallback) {
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return fallback;
        }
    }

    private double decimal(Object value, double fallback) {
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return fallback;
        }
    }

    private void loadItems() {
        definitions.clear();

        File[] files = itemsFolder.listFiles(
                (dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));

        if (files == null) return;

        for (File file : files) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);

            String id = y.getString("id",
                    file.getName().replace(".yml", ""))
                    .toLowerCase(Locale.ROOT);

            ItemDefinition d = new ItemDefinition();
            d.id = id;

            Material material = Material.matchMaterial(
                    y.getString("material", "BLAZE_ROD"));

            d.material = material == null ? Material.BLAZE_ROD : material;
            d.name = y.getString("name", "&e" + id);
            d.lore = y.getStringList("lore");
            d.glow = y.getBoolean("glow", false);
            d.cooldown = Math.max(0, y.getInt("cooldown", 3));
            d.headOwner = y.getString("head-owner", "");
            d.textureBase64 = y.getString("texture-base64", "");

            d.triggers.clear();

            for (String trigger : y.getStringList("triggers")) {
                try {
                    d.triggers.add(Trigger.valueOf(
                            trigger.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {}
            }

            if (d.triggers.isEmpty()) {
                d.triggers.add(Trigger.RIGHT_CLICK);
            }

            for (Map<?, ?> map : y.getMapList("actions")) {
                ItemAction a = new ItemAction();

                try {
                    a.type = ActionType.valueOf(
                            String.valueOf(map.get("type"))
                                    .toUpperCase(Locale.ROOT));
                } catch (Exception ignored) {}

                if (map.get("value") != null) {
                    a.value = String.valueOf(map.get("value"));
                }

                if (map.get("extra") != null) {
                    a.extra = String.valueOf(map.get("extra"));
                }

                a.amplifier = number(map.get("amplifier"), 0);
                a.duration = number(map.get("duration"), 10);
                a.volume = (float) decimal(map.get("volume"), 1);
                a.pitch = (float) decimal(map.get("pitch"), 1);

                d.actions.add(a);
            }

            definitions.put(id, d);
        }
    }

    private void save(ItemDefinition d) {
        YamlConfiguration y = new YamlConfiguration();

        y.set("id", d.id);
        y.set("material", d.material.name());
        y.set("name", d.name);
        y.set("lore", d.lore);
        y.set("glow", d.glow);
        y.set("cooldown", d.cooldown);
        y.set("head-owner", d.headOwner);
        y.set("texture-base64", d.textureBase64);

        y.set("triggers",
                d.triggers.stream().map(Enum::name).toList());

        List<Map<String, Object>> actions = new ArrayList<>();

        for (ItemAction a : d.actions) {
            Map<String, Object> map = new LinkedHashMap<>();

            map.put("type", a.type.name());
            map.put("value", a.value);
            map.put("extra", a.extra);
            map.put("amplifier", a.amplifier);
            map.put("duration", a.duration);
            map.put("volume", a.volume);
            map.put("pitch", a.pitch);

            actions.add(map);
        }

        y.set("actions", actions);

        try {
            y.save(new File(itemsFolder, d.id + ".yml"));
        } catch (Exception e) {
            getLogger().severe("Save error: " + e.getMessage());
        }
    }

    private void saveAll() {
        for (ItemDefinition d : definitions.values()) {
            save(d);
        }
    }

    private ItemStack makeItem(ItemDefinition d) {
        ItemStack item = new ItemStack(d.material);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) return item;

        meta.setDisplayName(color(d.name));
        meta.setLore(d.lore.stream().map(this::color).toList());

        meta.getPersistentDataContainer().set(
                itemIdKey, PersistentDataType.STRING, d.id);

        if (d.glow) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }

        if (meta instanceof SkullMeta skull) {
            if (!d.headOwner.isBlank()) {
                skull.setOwningPlayer(Bukkit.getOfflinePlayer(d.headOwner));
            }

            if (!d.textureBase64.isBlank()) {
                applyTexture(skull, d.textureBase64);
            }
        }

        item.setItemMeta(meta);
        return item;
    }

    private void applyTexture(SkullMeta skull, String base64) {
        try {
            String json = new String(
                    Base64.getDecoder().decode(base64),
                    StandardCharsets.UTF_8);

            Matcher matcher = Pattern.compile(
                    "\"url\"\\s*:\\s*\"(https?://[^\"]+)\"")
                    .matcher(json);

            if (!matcher.find()) return;

            PlayerProfile profile =
                    Bukkit.createPlayerProfile(UUID.randomUUID());

            PlayerTextures textures = profile.getTextures();
            textures.setSkin(new URL(matcher.group(1)));

            profile.setTextures(textures);
            skull.setOwnerProfile(profile);

        } catch (Exception e) {
            getLogger().warning("Texture error: " + e.getMessage());
        }
    }

    private String getCustomId(ItemStack item) {
        if (item == null || item.getType().isAir()
                || !item.hasItemMeta()) return null;

        return item.getItemMeta()
                .getPersistentDataContainer()
                .get(itemIdKey, PersistentDataType.STRING);
    }

    private void trigger(Player player, ItemStack item, Trigger trigger) {
        String id = getCustomId(item);
        if (id == null) return;

        ItemDefinition d = definitions.get(id);

        if (d == null || !d.triggers.contains(trigger)) return;

        String key = player.getUniqueId() + ":" + id;
        long now = System.currentTimeMillis();

        if (cooldowns.getOrDefault(key, 0L) > now) return;

        cooldowns.put(key, now + d.cooldown * 1000L);

        for (ItemAction action : d.actions) {
            execute(player, action);
        }
    }

    private void execute(Player player, ItemAction a) {
        switch (a.type) {
            case POTION -> {
                PotionEffectType type =
                        PotionEffectType.getByName(
                                a.extra.toUpperCase(Locale.ROOT));

                if (type != null) {
                    player.addPotionEffect(new PotionEffect(
                            type,
                            Math.max(1, a.duration) * 20,
                            Math.max(0, a.amplifier),
                            true, true, true));
                }
            }

            case SOUND -> {
                try {
                    player.playSound(
                            player.getLocation(),
                            Sound.valueOf(a.extra.toUpperCase(Locale.ROOT)),
                            a.volume,
                            a.pitch);
                } catch (IllegalArgumentException ignored) {}
            }

            case MESSAGE ->
                    player.sendMessage(color(
                            a.value.replace("{player}", player.getName())));

            case TITLE ->
                    player.sendTitle(
                            color(a.value.replace("{player}", player.getName())),
                            color(a.extra),
                            10, 50, 10);

            case COMMAND ->
                    Bukkit.dispatchCommand(
                            Bukkit.getConsoleSender(),
                            a.value.replace("{player}", player.getName()));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();

        if (e.getHand() == EquipmentSlot.OFF_HAND) {
            if (p.isSneaking()
                    && (e.getAction() == Action.RIGHT_CLICK_AIR
                    || e.getAction() == Action.RIGHT_CLICK_BLOCK)) {

                trigger(p, p.getInventory().getItemInOffHand(),
                        Trigger.OFFHAND_SHIFT);
            }
            return;
        }

        if (e.getAction() == Action.RIGHT_CLICK_AIR
                || e.getAction() == Action.RIGHT_CLICK_BLOCK) {

            trigger(p, e.getItem(), Trigger.RIGHT_CLICK);

        } else if (e.getAction() == Action.LEFT_CLICK_AIR
                || e.getAction() == Action.LEFT_CLICK_BLOCK) {

            trigger(p, e.getItem(), Trigger.LEFT_CLICK);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking()) return;

        trigger(e.getPlayer(),
                e.getPlayer().getInventory().getItemInMainHand(),
                Trigger.SNEAK);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {

        if (!sender.hasPermission("hinuroitems.admin")) {
            msg(sender, "&cНедостаточно прав.");
            return true;
        }

        if (args.length == 0) {
            msg(sender, "&e/hi create <id> | /hi edit <id> | /hi give <id> <ник> | /hi list | /hi reload");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (!(sender instanceof Player p) || args.length < 2) {
                    msg(sender, "&c/hi create <id>");
                    return true;
                }

                String id = args[1].toLowerCase(Locale.ROOT);

                if (!id.matches("[a-z0-9_-]+")) {
                    msg(sender, "&cID: только a-z, 0-9, _ и -.");
                    return true;
                }

                if (definitions.containsKey(id)) {
                    msg(sender, "&cТакой ID уже существует.");
                    return true;
                }

                ItemStack hand = p.getInventory().getItemInMainHand();

                if (hand.getType().isAir()) {
                    msg(sender, "&cВозьми предмет в главную руку.");
                    return true;
                }

                ItemDefinition d = new ItemDefinition();
                d.id = id;
                d.material = hand.getType();

                if (hand.hasItemMeta()
                        && hand.getItemMeta().hasDisplayName()) {
                    d.name = ChatColor.stripColor(
                            hand.getItemMeta().getDisplayName());
                }

                definitions.put(id, d);
                save(d);

                p.getInventory().addItem(makeItem(d));
                msg(p, "&aСоздан предмет &e" + id);
            }

            case "edit" -> {
                if (!(sender instanceof Player p) || args.length < 2) {
                    msg(sender, "&c/hi edit <id>");
                    return true;
                }

                ItemDefinition d =
                        definitions.get(args[1].toLowerCase(Locale.ROOT));

                if (d == null) {
                    msg(sender, "&cПредмет не найден.");
                    return true;
                }

                openEditor(p, d);
            }

            case "give" -> {
                if (args.length < 3) {
                    msg(sender, "&c/hi give <id> <ник>");
                    return true;
                }

                ItemDefinition d =
                        definitions.get(args[1].toLowerCase(Locale.ROOT));

                Player target = Bukkit.getPlayerExact(args[2]);

                if (d == null || target == null) {
                    msg(sender, "&cПредмет или игрок не найден.");
                    return true;
                }

                Map<Integer, ItemStack> leftovers =
                        target.getInventory().addItem(makeItem(d));

                leftovers.values().forEach(item ->
                        target.getWorld().dropItemNaturally(
                                target.getLocation(), item));

                msg(sender, "&aПредмет выдан игроку " + target.getName());
            }

            case "list" ->
                    msg(sender, "&eПредметы: &f"
                            + String.join(", ", definitions.keySet()));

            case "reload" -> {
                reloadConfig();
                loadItems();
                msg(sender, "&aКонфиги перезагружены.");
            }

            default -> msg(sender, "&cНеизвестная команда.");
        }

        return true;
    }

    private void openEditor(Player p, ItemDefinition d) {
        editing.put(p.getUniqueId(), d.id);

        Inventory inv = Bukkit.createInventory(
                null, 54, color("&8HinuroItems &7» &6" + d.id));

        fill(inv);

        inv.setItem(10, button(Material.NAME_TAG,
                "&eНазвание", "&7" + d.name, "&aИзменить через чат"));

        inv.setItem(11, button(Material.WRITABLE_BOOK,
                "&eLore", "&7Строк: " + d.lore.size(),
                "&aСтроки через |"));

        inv.setItem(12, button(Material.ITEM_FRAME,
                "&eМатериал", "&7" + d.material.name(),
                "&aСледующий материал"));

        inv.setItem(13, button(Material.PLAYER_HEAD,
                "&eГолова игрока", "&7" + d.headOwner,
                "&aВведи ник в чат"));

        inv.setItem(14, button(Material.PAPER,
                "&eBase64 текстура",
                "&7" + (d.textureBase64.isBlank() ? "Не задана" : "Задана"),
                "&aВведи Base64 в чат"));

        inv.setItem(15, button(
                d.glow ? Material.ENCHANTED_BOOK : Material.BOOK,
                "&eСвечение", "&7" + d.glow, "&aПереключить"));

        inv.setItem(16, button(Material.CLOCK,
                "&eCooldown", "&7" + d.cooldown + " сек.",
                "&aИзменить"));

        inv.setItem(28, button(Material.LEVER,
                "&eТриггеры", "&7" + d.triggers,
                "&aПереключить"));

        inv.setItem(30, button(Material.EMERALD,
                "&aДобавить действие",
                "&7Действий: " + d.actions.size()));

        int selected = selectedActions.getOrDefault(p.getUniqueId(), 0);

        if (!d.actions.isEmpty()) {
            selected = Math.min(selected, d.actions.size() - 1);
            selectedActions.put(p.getUniqueId(), selected);

            ItemAction a = d.actions.get(selected);

            inv.setItem(32, button(Material.BOOK,
                    "&eДействие #" + (selected + 1),
                    "&7Тип: " + a.type,
                    "&7Значение: " + a.value,
                    "&7Дополнительно: " + a.extra));

            inv.setItem(33, button(Material.ARROW,
                    "&eСледующее действие"));

            inv.setItem(34, button(Material.BARRIER,
                    "&cУдалить действие"));

            inv.setItem(35, button(Material.HOPPER,
                    "&eТип действия", "&7" + a.type));

            inv.setItem(36, button(Material.NAME_TAG,
                    "&eДоп. параметр", "&7" + a.extra));

            inv.setItem(37, button(Material.CLOCK,
                    "&eДлительность", "&7" + a.duration));

            inv.setItem(38, button(Material.EXPERIENCE_BOTTLE,
                    "&eУровень эффекта", "&7" + (a.amplifier + 1)));
        } else {
            inv.setItem(32, button(Material.BOOK, "&7Нет действий"));
        }

        inv.setItem(49, button(Material.LIME_CONCRETE,
                "&aСОХРАНИТЬ"));

        inv.setItem(50, button(Material.RED_CONCRETE,
                "&cЗАКРЫТЬ"));

        p.openInventory(inv);
    }

        private ItemStack button(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(color(name));

            List<String> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(color(line));
            }

            meta.setLore(lines);
            item.setItemMeta(meta);
        }

        return item;
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private void fill(Inventory inv) {
        ItemStack glass = button(
                Material.GRAY_STAINED_GLASS_PANE, " "
        );

        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) {
                inv.setItem(i, glass);
            }
        }
    }
        }
