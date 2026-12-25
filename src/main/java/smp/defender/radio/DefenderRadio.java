package smp.defender.radio;

import smp.defender.common.*;
import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import java.util.*;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class DefenderRadio extends JavaPlugin implements Listener {
    static final int CHANNELS = 9;
    private static final String ITEM = "minecraft:paper[max_stack_size=1,"
        + "consumable={consume_seconds:100000,animation:\"toot_horn\",has_consume_particles:false,sound:\"minecraft:intentionally_empty\"},"
        + "use_effects={can_sprint:true,speed_multiplier:1.0}]";

    private NamespacedKey key, muteKey;
    private Locks locks;
    private RadioMenu menu;
    private Screens screens;
    private volatile Map<UUID, Set<UUID>> live = Map.of();
    private final Map<UUID, Integer> talking = new HashMap<>();
    private final Map<UUID, Set<Integer>> members = new HashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private volatile double stutter, crackle, tone;
    private double nearby;
    private Set<String> screenNames = Set.of();
    private VoiceBridge voice;
    private int tick;
    private Recipes recipes;

    @Override public void onEnable() {
        if (!OldData.start(this)) return;
        key = Keys.of("channel");
        muteKey = Keys.of("muted");
        BukkitVoicechatService service = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) {
            getLogger().severe("Simple Voice Chat is not available, radios are disabled.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        loadSettings();
        locks = new Locks(this);
        screens = new Screens(this);
        menu = new RadioMenu(this, screens);
        voice = new VoiceBridge(this);
        service.registerPlugin(voice);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(menu, this);
        recipes = new Recipes(this);
        ShapedRecipe recipe = new ShapedRecipe(Keys.of("walkie"), create(1));
        recipe.shape(" L ", "IRI", "INI");
        recipe.setIngredient('L', Material.LIGHTNING_ROD);
        recipe.setIngredient('I', Material.IRON_INGOT);
        recipe.setIngredient('R', Material.REDSTONE);
        recipe.setIngredient('N', Material.NOTE_BLOCK);
        getServer().addRecipe(recipe);
        getServer().getScheduler().runTaskTimer(this, this::update, 1, 1);
    }

    @Override public void onDisable() {
        live = Map.of();
        if (voice != null) voice.close();
        if (screens != null) screens.close();
        for (var e : bars.entrySet()) {
            Player p = getServer().getPlayer(e.getKey());
            if (p != null) p.hideBossBar(e.getValue());
        }
        bars.clear();
    }

    private void loadSettings() {
        reloadConfig();
        stutter = getConfig().getDouble("stutter", 0.4);
        crackle = getConfig().getDouble("crackle", 0.35);
        tone = getConfig().getDouble("radio-sound", 0.7);
        Set<String> names = new HashSet<>();
        for (String n : getConfig().getStringList("screen-names")) names.add(n.toLowerCase(Locale.ROOT));
        screenNames = names;
        nearby = Math.max(0, getConfig().getDouble("quiet-within-blocks", 24));
    }

    RadioEffect newEffect() { return new RadioEffect(stutter, crackle, tone, System.nanoTime()); }

    Set<UUID> receiversOf(UUID speaker) { return live.getOrDefault(speaker, Set.of()); }

    private ItemStack create(int channel) {
        ItemStack item = getServer().getItemFactory().createItemStack(ITEM);
        setChannel(item, channel);
        return item;
    }

    private void setChannel(ItemStack item, int channel) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, channel);
        meta.setItemModel(screen(channel, "n0"));
        meta.itemName(Component.text("Walkie-Talkie", NamedTextColor.GOLD));
        meta.lore(List.of(line("Channel " + channel, NamedTextColor.GREEN),
            line("Hold right-click to talk", NamedTextColor.GRAY),
            line("Sneak + right-click: open the radio", NamedTextColor.GRAY),
            line("Sneak + left-click: next channel", NamedTextColor.GRAY)));
        item.setItemMeta(meta);
    }

    private static NamespacedKey screen(int channel, String state) {
        return new NamespacedKey("stalin", "radio_" + channel + "_" + state);
    }

    /** Makes the screen on a held radio show who is talking, or how many others are connected. */
    private void refreshScreen(Player p) {
        if (talking.containsKey(p.getUniqueId())) return; // the pack shows ON AIR by itself
        for (EquipmentSlot hand : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.OFF_HAND}) {
            ItemStack item = p.getInventory().getItem(hand);
            int c = channel(item);
            if (c == 0) continue;
            int others = 0;
            String state = null;
            for (Player o : getServer().getOnlinePlayers()) {
                if (o.equals(p) || !listens(o, c) || !locks.allowed(p.getUniqueId(), c)) continue;
                others++;
                if (state == null && Objects.equals(talking.get(o.getUniqueId()), c)) {
                    String name = o.getName().toLowerCase(Locale.ROOT);
                    state = screenNames.contains(name) ? "rx_" + name : "rx";
                }
            }
            NamespacedKey model = screen(c, state != null ? state : "n" + Math.min(4, others));
            ItemMeta meta = item.getItemMeta();
            if (model.equals(meta.getItemModel())) continue;
            meta.setItemModel(model);
            item.setItemMeta(meta);
            p.getInventory().setItem(hand, item);
        }
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    /** The channel of a radio, or 0 when the item is not one. */
    int channel(ItemStack item) {
        if (item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) return 0;
        Integer c = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
        return c == null ? 0 : c;
    }

    private boolean listens(Player p, int channel) {
        return members.getOrDefault(p.getUniqueId(), Set.of()).contains(channel);
    }

    /** Re-reads who carries which channel and tells the others when someone joins or leaves one. */
    void refreshMembers() {
        Map<UUID, Set<Integer>> now = new HashMap<>();
        for (Player p : getServer().getOnlinePlayers()) {
            Set<Integer> set = new TreeSet<>();
            for (ItemStack item : p.getInventory().getContents()) { int c = channel(item); if (c > 0 && locks.allowed(p.getUniqueId(), c)) set.add(c); }
            now.put(p.getUniqueId(), set);
        }
        for (Player p : getServer().getOnlinePlayers()) {
            Set<Integer> before = members.getOrDefault(p.getUniqueId(), Set.of()), after = now.get(p.getUniqueId());
            for (int c = 1; c <= CHANNELS; c++) {
                if (before.contains(c) == after.contains(c)) continue;
                boolean joined = after.contains(c);
                for (Player o : getServer().getOnlinePlayers())
                    if (!o.equals(p) && now.get(o.getUniqueId()).contains(c))
                        o.sendActionBar(Component.text(p.getName() + (joined ? " joined CH " : " left CH ") + c,
                            joined ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            }
        }
        members.clear();
        members.putAll(now);
    }

    /** The bar at the top of the screen while a radio is in either hand. */
    private void refreshBars() {
        menu.refresh();
        for (Player p : getServer().getOnlinePlayers()) {
            refreshScreen(p);
            int c = channel(p.getInventory().getItemInMainHand());
            if (c == 0) c = channel(p.getInventory().getItemInOffHand());
            BossBar bar = bars.get(p.getUniqueId());
            if (c == 0) {
                if (bar != null) { p.hideBossBar(bar); bars.remove(p.getUniqueId()); }
                continue;
            }
            TextComponent.Builder title = Component.text().append(Component.text("CH " + c, NamedTextColor.GOLD, TextDecoration.BOLD));
            boolean busy = false, anyone = false, shut = !locks.allowed(p.getUniqueId(), c);
            if (shut) title.append(Component.text("  |  LOCKED, sneak + right-click to type the password", NamedTextColor.RED));
            else if (muted(p)) title.append(Component.text("  |  MUTED", NamedTextColor.RED));
            for (Player o : getServer().getOnlinePlayers()) {
                if (shut || !listens(o, c)) continue;
                boolean speaking = Objects.equals(talking.get(o.getUniqueId()), c), ok = voice.hasVoice(o.getUniqueId());
                busy |= speaking;
                anyone |= !o.equals(p);
                title.append(Component.text("  |  ", NamedTextColor.DARK_GRAY)).append(Component.text(
                    (speaking ? "● " : "") + (o.equals(p) ? "You" : o.getName()) + (ok ? "" : " (no voice)"),
                    speaking ? NamedTextColor.RED : ok ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            }
            if (!anyone && !shut) title.append(Component.text("  |  nobody else here", NamedTextColor.GRAY));
            if (bar == null) {
                bar = BossBar.bossBar(title.build(), 1f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
                bars.put(p.getUniqueId(), bar);
                p.showBossBar(bar);
            }
            bar.name(title.build());
            bar.color(busy ? BossBar.Color.RED : BossBar.Color.GREEN);
        }
    }

    private void update() {
        if (tick++ % 10 == 0) refreshMembers();
        Map<UUID, Integer> now = new HashMap<>();
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.isDead() || !p.isHandRaised()) continue;
            int c = channel(p.getActiveItem());
            if (c > 0 && locks.allowed(p.getUniqueId(), c)) now.put(p.getUniqueId(), c);
        }
        if (now.isEmpty() && talking.isEmpty()) { if (tick % 5 == 0) refreshBars(); return; }
        Map<UUID, Set<UUID>> next = new HashMap<>();
        for (var e : now.entrySet()) {
            Player speaker = getServer().getPlayer(e.getKey());
            int c = e.getValue();
            boolean started = !Objects.equals(talking.get(e.getKey()), c);
            if (started) speaker.getWorld().playSound(speaker, "stalin:radio.talk_start", SoundCategory.PLAYERS, 0.5f, 1f);
            if (started || tick % 10 == 0) speaker.sendActionBar(Component.text("● ON AIR  CH " + c, NamedTextColor.RED));
            Set<UUID> to = new HashSet<>();
            for (Player r : getServer().getOnlinePlayers()) {
                if (r.equals(speaker) || !listens(r, c) || muted(r)) continue;
                if (started) r.playSound(r, "stalin:radio.incoming", SoundCategory.PLAYERS, 0.5f, 1f);
                if (!now.containsKey(r.getUniqueId()) && (started || tick % 10 == 0))
                    r.sendActionBar(Component.text(speaker.getName() + " is talking  CH " + c, NamedTextColor.GREEN));
                boolean near = r.getWorld().equals(speaker.getWorld())
                    && r.getLocation().distanceSquared(speaker.getLocation()) < nearby * nearby;
                if (!near) to.add(r.getUniqueId());
            }
            next.put(e.getKey(), Set.copyOf(to));
        }
        for (var e : talking.entrySet()) {
            if (now.containsKey(e.getKey())) continue;
            voice.hangUp(e.getKey());
            for (Player r : getServer().getOnlinePlayers())
                if (r.getUniqueId().equals(e.getKey()) || listens(r, e.getValue()) && !muted(r)) r.playSound(r, "stalin:radio.talk_end", SoundCategory.PLAYERS, 0.5f, 1f);
        }
        boolean changed = !talking.equals(now);
        talking.clear();
        talking.putAll(now);
        live = Map.copyOf(next);
        if (changed || tick % 5 == 0) refreshBars();
    }

    Locks locks() { return locks; }

    boolean muted(Player p) { return p.getPersistentDataContainer().has(muteKey, PersistentDataType.BYTE); }

    void toggleMute(Player p) {
        if (muted(p)) p.getPersistentDataContainer().remove(muteKey);
        else p.getPersistentDataContainer().set(muteKey, PersistentDataType.BYTE, (byte) 1);
    }

    boolean canUnlock(Player p, int c) { return locks.ownedBy(p.getUniqueId(), c) || p.hasPermission("defender.unlock"); }

    /** The next channel in a direction that this player may use. Channel 1 can never be locked. */
    int step(Player p, int from, int by) {
        int c = from;
        do c = (c - 1 + by + CHANNELS) % CHANNELS + 1; while (c != from && !locks.allowed(p.getUniqueId(), c));
        return c;
    }

    void tune(Player p, EquipmentSlot hand, int to) {
        ItemStack item = p.getInventory().getItem(hand);
        if (channel(item) == 0) return;
        setChannel(item, to);
        p.getInventory().setItem(hand, item);
        refreshMembers();
    }

    RadioScreen.State stateFor(Player p, int c) {
        boolean allowed = locks.allowed(p.getUniqueId(), c);
        List<RadioScreen.Person> people = new ArrayList<>();
        if (allowed) for (Player o : getServer().getOnlinePlayers())
            if (!o.equals(p) && listens(o, c))
                people.add(new RadioScreen.Person(o.getName(), Objects.equals(talking.get(o.getUniqueId()), c), voice.hasVoice(o.getUniqueId())));
        people.sort(Comparator.comparing((RadioScreen.Person o) -> !o.talking()).thenComparing(RadioScreen.Person::name));
        return new RadioScreen.State(c, allowed, locks.locked(c), canUnlock(p, c), muted(p), locks.channels(), people);
    }

    @EventHandler public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        int c = channel(e.getItem());
        if (c == 0 || e.getAction() == Action.PHYSICAL) return;
        if (!p.isSneaking()) {
            if (e.getAction() == Action.RIGHT_CLICK_AIR && !locks.allowed(p.getUniqueId(), c)) {
                e.setCancelled(true);
                p.sendActionBar(Component.text("Channel " + c + " is locked. Sneak + right-click to type the password.", NamedTextColor.RED));
            }
            return;
        }
        e.setCancelled(true);
        EquipmentSlot hand = e.getHand();
        Screens.click(p);
        if (e.getAction().isRightClick()) {
            getServer().getScheduler().runTask(this, () -> menu.open(p, hand));
            return;
        }
        int next = step(p, c, 1);
        tune(p, hand, next);
        p.sendActionBar(Component.text("Channel " + next, NamedTextColor.GOLD));
    }

    @EventHandler public void onConsume(PlayerItemConsumeEvent e) {
        if (channel(e.getItem()) > 0) e.setCancelled(true);
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipe(Keys.of("walkie"));
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) {
        members.remove(e.getPlayer().getUniqueId());
        bars.remove(e.getPlayer().getUniqueId());
    }

    @Override public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (cmd.getName().equals("recipes")) {
            if (s instanceof Player p) recipes.open(p, 0);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            loadSettings();
            voice.close();
            s.sendMessage(Component.text("Radio settings reloaded.", NamedTextColor.GREEN));
            return true;
        }
        Player target = args.length > 0 ? getServer().getPlayerExact(args[0]) : s instanceof Player p ? p : null;
        if (target == null) { s.sendMessage(Component.text("Player not found. Use /walkie <player>", NamedTextColor.RED)); return true; }
        for (ItemStack left : target.getInventory().addItem(create(1)).values())
            target.getWorld().dropItem(target.getLocation(), left);
        s.sendMessage(Component.text("Gave a walkie-talkie to " + target.getName(), NamedTextColor.GREEN));
        return true;
    }
}
