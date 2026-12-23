package com.aquamc.aquaguard;

import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.util.Vector;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Main-thread Bukkit events. Times are SERVER TICKS from the plugin's own tick counter (one increment per
 * main-thread tick), so gaps are exact and immune to packet jitter. Not compiled in this sandbox (plugin glue).
 */
public final class BukkitListeners implements Listener {

    private final AquaGuard plugin;

    public BukkitListeners(AquaGuard plugin) { this.plugin = plugin; }

    private void with(UUID id, Consumer<PlayerData> c) {
        PlayerData d = plugin.peek(id);
        if (d == null) return;
        synchronized (d) { c.accept(d); }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        long tick = plugin.serverTick();
        with(e.getPlayer().getUniqueId(), d -> plugin.pipeline().place(d, tick));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        long tick = plugin.serverTick();
        with(e.getPlayer().getUniqueId(), d -> plugin.pipeline().breakBlock(d, tick));
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        HumanEntity h = e.getPlayer();
        if (!(h instanceof Player p)) return;
        long now = System.currentTimeMillis();
        long tick = plugin.serverTick();
        with(p.getUniqueId(), d -> plugin.pipeline().containerOpen(d, now, tick));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        HumanEntity h = e.getPlayer();
        if (!(h instanceof Player p)) return;
        long now = System.currentTimeMillis();
        with(p.getUniqueId(), d -> plugin.pipeline().containerClose(d, now));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        long tick = plugin.serverTick();
        with(p.getUniqueId(), d -> plugin.pipeline().containerClick(d, tick));
    }

    @EventHandler
    public void onTotem(EntityResurrectEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        long now = System.currentTimeMillis();
        with(p.getUniqueId(), d -> d.totemPops.add(now));
    }

    @EventHandler
    public void onVelocity(PlayerVelocityEvent e) {
        Vector v = e.getVelocity();
        long now = System.currentTimeMillis();
        with(e.getPlayer().getUniqueId(), d -> d.knockback.add(now, v.getX(), v.getY(), v.getZ()));
    }
}
