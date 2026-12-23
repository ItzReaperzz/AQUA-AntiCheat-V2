package com.aquamc.aquaguard;

import com.github.retrooper.packetevents.PacketEvents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Plugin entry point. Audit fixes: no block or effect sampling (nothing consumed it), a server tick counter for
 * exact event timing, a server-clock heartbeat for tick-stream health, and a bounded log queue.
 * Not compiled in this sandbox (plugin glue).
 */
public final class AquaGuard extends JavaPlugin implements Listener {

    private final Map<UUID, PlayerData> players = new ConcurrentHashMap<>();
    private final List<String> warnings = new ArrayList<>();
    private final AtomicLong internalErrors = new AtomicLong();
    private int samplerRound;

    private CheckManager checks;
    private ViolationManager violations;
    private AlertManager alerts;
    private LagGate lagGate;
    private FlagLogger flagLog;
    private Pipeline pipeline;
    private PacketHandler packetHandler;
    private volatile int online;
    private volatile long serverTick;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var src = new BukkitConfigSource(getConfig());

        this.flagLog = new FlagLogger(this);
        this.alerts = new AlertManager(this);
        this.lagGate = new LagGate(LagGate.Limits.from(src));
        this.checks = new CheckManager(src, warnings);
        this.violations = new ViolationManager(this);
        this.pipeline = new Pipeline(checks, violations);

        this.packetHandler = new PacketHandler(this);
        PacketEvents.getAPI().getEventManager().registerListener(packetHandler);

        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(new LaunchListener(this), this);
        pm.registerEvents(new BukkitListeners(this), this);
        getCommand("aquaguard").setExecutor(new AquaGuardCommand(this));

        // Exact server tick counter: one increment per main-thread tick.
        Bukkit.getScheduler().runTaskTimer(this, () -> serverTick++, 1L, 1L);

        // Server heartbeat every 2 ticks (100 ms): hotbar, held slot, bypass, ping sampling, tick-stream check.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            boolean pingRound = (samplerRound++ % 5) == 0;
            lagGate.updateServer(Bukkit.getTPS()[0], Bukkit.getAverageTickTime());
            online = Bukkit.getOnlinePlayers().size();
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                PlayerData d = players.get(p.getUniqueId());
                if (d != null) sample(p, d, pingRound, now);
            }
        }, 2L, 2L);

        long periodTicks = 20L * 10;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            long decayMs = getConfig().getLong("vl-decay-seconds", 60) * 1000L;
            long now = System.currentTimeMillis();
            for (PlayerData d : players.values()) d.decay(now, decayMs);
        }, periodTicks, periodTicks);

        for (String w : warnings) getLogger().warning("[config] " + w);
        getLogger().info("AquaGuard " + getDescription().getVersion() + " enabled with "
                + checks.all().size() + " implemented check(s), all in shadow mode unless configured otherwise.");
    }

    private void sample(Player p, PlayerData d, boolean pingRound, long now) {
        PlayerInventory inv = p.getInventory();
        String[] hb = new String[9];
        for (int i = 0; i < 9; i++) {
            ItemStack it = inv.getItem(i);
            hb[i] = it == null ? "" : it.getType().name();
        }
        boolean bypass = p.hasPermission("aquaguard.bypass");
        if (pingRound) d.addPing(p.getPing());
        synchronized (d) {
            d.hotbar = hb;
            d.syncSlot(inv.getHeldItemSlot());
            d.bypass = bypass;
            pipeline.heartbeat(d, now, lagGate);
        }
    }

    @Override
    public void onDisable() {
        if (packetHandler != null) PacketEvents.getAPI().getEventManager().unregisterListener(packetHandler);
        players.clear();
        if (flagLog != null) flagLog.close();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        players.remove(event.getPlayer().getUniqueId());
    }

    /** Reloads config.yml and every check's settings. Returns the warnings produced. */
    public List<String> reloadSettings() {
        reloadConfig();
        var src = new BukkitConfigSource(getConfig());
        warnings.clear();
        checks.reload(src, warnings);
        lagGate.setLimits(LagGate.Limits.from(src));
        for (String w : warnings) getLogger().warning("[config] " + w);
        return new ArrayList<>(warnings);
    }

    public void recordInternalError(String where, Throwable t) {
        long n = internalErrors.incrementAndGet();
        if (n <= 20 || n % 500 == 0) {
            getLogger().warning("Internal error in " + where + " (#" + n + "): " + t);
        }
    }

    public long internalErrorCount() { return internalErrors.get(); }

    public PlayerData dataFor(Player player) {
        return players.computeIfAbsent(player.getUniqueId(), id -> new PlayerData(id, player.getName()));
    }

    public PlayerData peek(UUID id) { return players.get(id); }

    public int onlineCount() { return online; }

    /** Exact server tick, incremented once per main-thread tick. */
    public long serverTick() { return serverTick; }

    public List<String> warnings() { return warnings; }

    public CheckManager checks() { return checks; }
    public Pipeline pipeline() { return pipeline; }
    public ViolationManager violations() { return violations; }
    public AlertManager alerts() { return alerts; }
    public LagGate lagGate() { return lagGate; }
    public FlagLogger flagLog() { return flagLog; }
}
