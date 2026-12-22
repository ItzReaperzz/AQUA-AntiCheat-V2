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
 * Main-thread Bukkit events the packet stream does not give directly (placements, breaks, container sessions,
 * totem pops, server knockback). Each write runs under the player monitor and goes through the Pipeline.
 * Not compiled in this sandbox (needs the Paper API): verify on the first GitHub build.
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
        long now = System.currentTimeMillis();
        with(e.getPlayer().getUniqueId(), d -> plugin.pipeline().place(d, now));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        long now = System.currentTimeMillis();
        with(e.getPlayer().getUniqueId(), d -> plugin.pipeline().breakBlock(d, now));
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        HumanEntity h = e.getPlayer();
        if (!(h instanceof Player p)) return;
        long now = System.currentTimeMillis();
        with(p.getUniqueId(), d -> plugin.pipeline().containerOpen(d, now));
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
        long now = System.currentTimeMillis();
        with(p.getUniqueId(), d -> plugin.pipeline().containerClick(d, now));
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
