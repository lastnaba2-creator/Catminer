package me.catminer;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Punch with an empty hand and everyone nearby sees a cat doing the mining.
 * Server-side only: no client mods or resource packs needed.
 */
public final class CatMinerPlugin extends JavaPlugin implements Listener, TabExecutor {

    private static final class Session {
        final Cat cat;
        final boolean addedInvisibility;
        long lastPunch;
        long animStart;

        Session(Cat cat, boolean addedInvisibility, long now) {
            this.cat = cat;
            this.addedInvisibility = addedInvisibility;
            this.lastPunch = now;
            this.animStart = now;
        }
    }

    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Set<UUID> optedOut = new HashSet<>();
    private final Random random = new Random();

    private NamespacedKey catKey;
    private long tick;

    private int holdTicks;
    private boolean hidePlayer;
    private String catTypeName;
    private double offsetBack;
    private int punchTicks;
    private double lunge;
    private double hop;
    private double headDip;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        catKey = new NamespacedKey(this, "cat");
        loadSettings();

        Bukkit.getPluginManager().registerEvents(this, this);
        getCommand("catminer").setExecutor(this);
        getCommand("catminer").setTabCompleter(this);

        Bukkit.getScheduler().runTaskTimer(this, this::onTick, 1L, 1L);
    }

    @Override
    public void onDisable() {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            endSession(id);
        }
    }

    private void loadSettings() {
        reloadConfig();
        holdTicks = Math.max(2, getConfig().getInt("hold-ticks", 10));
        hidePlayer = getConfig().getBoolean("hide-player", true);
        catTypeName = getConfig().getString("cat-type", "RANDOM");
        offsetBack = getConfig().getDouble("offset-back", 0.25);
        punchTicks = Math.max(2, getConfig().getInt("punch-ticks", 6));
        lunge = getConfig().getDouble("lunge", 0.6);
        hop = getConfig().getDouble("hop", 0.2);
        headDip = getConfig().getDouble("head-dip", 35.0);
    }

    // ---------------------------------------------------------------- events

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;

        Player player = event.getPlayer();
        if (optedOut.contains(player.getUniqueId())) return;
        if (!player.hasPermission("catminer.use")) return;
        if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) return;
        if (!player.getInventory().getItemInMainHand().getType().isAir()) return;

        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            startSession(player);
        } else {
            session.lastPunch = tick;
            // Start a new punch only once the previous one has finished, so it never snaps.
            if (tick - session.animStart >= punchTicks) session.animStart = tick;
            if (session.addedInvisibility) applyInvisibility(player);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamageCat(EntityDamageByEntityEvent event) {
        if (isOurCat(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteractCat(PlayerInteractEntityEvent event) {
        if (isOurCat(event.getRightClicked())) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        endSession(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        endSession(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        endSession(event.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- sessions

    private void startSession(Player player) {
        Location where = catLocation(player, 0.0);

        Cat cat = player.getWorld().spawn(where, Cat.class, c -> {
            c.setAI(false);
            c.setGravity(false);
            c.setInvulnerable(true);
            c.setSilent(true);
            c.setCollidable(false);
            c.setPersistent(false);
            c.setRemoveWhenFarAway(true);
            c.setCustomNameVisible(false);
            c.setSitting(false);
            c.setCatType(pickCatType());
            c.getPersistentDataContainer().set(catKey, PersistentDataType.BYTE, (byte) 1);
        });

        boolean addedInvisibility = false;
        if (hidePlayer && !player.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            applyInvisibility(player);
            addedInvisibility = true;
        }

        sessions.put(player.getUniqueId(), new Session(cat, addedInvisibility, tick));
    }

    private void applyInvisibility(Player player) {
        player.addPotionEffect(
                new PotionEffect(PotionEffectType.INVISIBILITY, holdTicks + 20, 0, false, false, false),
                true);
    }

    private void endSession(UUID id) {
        Session session = sessions.remove(id);
        if (session == null) return;
        finish(id, session);
    }

    private void finish(UUID id, Session session) {
        if (session.cat.isValid()) session.cat.remove();
        if (session.addedInvisibility) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
    }

    private void onTick() {
        tick++;
        Iterator<Map.Entry<UUID, Session>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Session> entry = it.next();
            UUID id = entry.getKey();
            Session session = entry.getValue();
            Player player = Bukkit.getPlayer(id);

            boolean stop = player == null
                    || !player.isOnline()
                    || player.isDead()
                    || player.getGameMode() == GameMode.SPECTATOR
                    || tick - session.lastPunch > holdTicks
                    || !session.cat.isValid();

            if (stop) {
                it.remove();
                finish(id, session);
            } else {
                session.cat.teleport(catLocation(player, punchAmount(session)));
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    /** 0 at rest, rises to 1 at the middle of a punch, back to 0 at the end. */
    private double punchAmount(Session session) {
        long elapsed = tick - session.animStart;
        if (elapsed < 0 || elapsed >= punchTicks) return 0.0;
        return Math.sin(Math.PI * elapsed / punchTicks);
    }

    private Location catLocation(Player player, double amount) {
        Location loc = player.getLocation();
        double rad = Math.toRadians(loc.getYaw());
        // Minecraft forward vector is (-sin(yaw), 0, cos(yaw)).
        double forward = -offsetBack + amount * lunge;
        loc.add(-Math.sin(rad) * forward, amount * hop, Math.cos(rad) * forward);

        // Cat looks roughly where the player looks, and dips its head into each punch.
        float basePitch = Math.max(-25f, Math.min(25f, loc.getPitch()));
        loc.setPitch((float) Math.min(70.0, basePitch + amount * headDip));
        return loc;
    }

    private Cat.Type pickCatType() {
        Cat.Type[] all = Cat.Type.values();
        if (!catTypeName.equalsIgnoreCase("RANDOM")) {
            try {
                return Cat.Type.valueOf(catTypeName.toUpperCase());
            } catch (IllegalArgumentException ignored) {
                getLogger().warning("Unknown cat-type '" + catTypeName + "', using a random one.");
            }
        }
        return all[random.nextInt(all.length)];
    }

    private boolean isOurCat(Entity entity) {
        return entity instanceof Cat
                && entity.getPersistentDataContainer().has(catKey, PersistentDataType.BYTE);
    }

    // ---------------------------------------------------------------- command

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Usage: /" + label + " <toggle|reload>");
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "toggle" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Only players can toggle the cat effect.");
                    return true;
                }
                UUID id = player.getUniqueId();
                if (optedOut.remove(id)) {
                    player.sendMessage("Cat Miner: on. Punch with an empty hand!");
                } else {
                    optedOut.add(id);
                    endSession(id);
                    player.sendMessage("Cat Miner: off.");
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("catminer.reload")) {
                    sender.sendMessage("You don't have permission to do that.");
                    return true;
                }
                loadSettings();
                sender.sendMessage("Cat Miner config reloaded.");
            }
            default -> sender.sendMessage("Usage: /" + label + " <toggle|reload>");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.add("toggle");
            if (sender.hasPermission("catminer.reload")) out.add("reload");
            out.removeIf(s -> !s.startsWith(args[0].toLowerCase()));
        }
        return out;
    }
}
