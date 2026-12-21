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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AquaGuard extends JavaPlugin implements Listener {

    private final Map<UUID, PlayerData> players = new ConcurrentHashMap<>();

    private CheckManager checks;
    private ViolationManager violations;
    private AlertManager alerts;
    private LagGate lagGate;
    private FlagLogger flagLog;
    private PacketHandler packetHandler;
    private volatile int online;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.flagLog = new FlagLogger(this);
        this.alerts = new AlertManager(this);
        this.lagGate = new LagGate(this);
        this.checks = new CheckManager(this);
        this.violations = new ViolationManager(this);

        this.packetHandler = new PacketHandler(this);
        PacketEvents.getAPI().getEventManager().registerListener(packetHandler);

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new LaunchListener(this), this);
        getCommand("aquaguard").setExecutor(new AquaGuardCommand(this));

        // Main-thread sampler (every 2 ticks): hotbar contents, held-slot sync, bypass, server health, ping (every 10 ticks).
        int[] round = {0};
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            boolean pingRound = (round[0]++ % 5) == 0;
            lagGate.update(Bukkit.getTPS()[0], Bukkit.getAverageTickTime());
            online = Bukkit.getOnlinePlayers().size();

            for (Player p : Bukkit.getOnlinePlayers()) {
                PlayerData d = players.get(p.getUniqueId());
                if (d == null) continue;
                PlayerInventory inv = p.getInventory();
                String[] hb = new String[9];
                for (int i = 0; i < 9; i++) {
                    ItemStack it = inv.getItem(i);
                    hb[i] = it == null ? "" : it.getType().name();
                }
                d.hotbar = hb;
                d.syncSlot(inv.getHeldItemSlot());
                d.bypass = p.hasPermission("aquaguard.bypass");
                if (pingRound) d.addPing(p.getPing());
            }
        }, 2L, 2L);

        // Violation level decay
        long periodTicks = 20L * 10;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            long decayMs = getConfig().getLong("vl-decay-seconds", 60) * 1000L;
            long now = System.currentTimeMillis();
            for (PlayerData d : players.values()) d.decay(now, decayMs);
        }, periodTicks, periodTicks);

        getLogger().info("AquaGuard " + getPluginMeta().getVersion() + " enabled with " + checks.all().size() + " check(s).");
    }

    @Override
    public void onDisable() {
        if (packetHandler != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetHandler);
        }
        players.clear();
        if (flagLog != null) flagLog.close();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        players.remove(event.getPlayer().getUniqueId());
    }

    public PlayerData dataFor(Player player) {
        return players.computeIfAbsent(player.getUniqueId(), id -> new PlayerData(id, player.getName()));
    }

    public PlayerData peek(UUID id) { return players.get(id); }

    public int onlineCount() { return online; }

    public CheckManager checks() { return checks; }
    public ViolationManager violations() { return violations; }
    public AlertManager alerts() { return alerts; }
    public LagGate lagGate() { return lagGate; }
    public FlagLogger flagLog() { return flagLog; }
}
