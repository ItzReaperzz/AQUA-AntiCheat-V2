package com.aquamc.aquaguard;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;

/** Confirms that a projectile really left the player's hand (a cooldown-rejected click launches nothing). */
public final class LaunchListener implements Listener {

    private final AquaGuard plugin;

    public LaunchListener(AquaGuard plugin) { this.plugin = plugin; }

    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player player)) return;
        String type = event.getEntityType().name();
        PlayerData data = plugin.peek(player.getUniqueId());
        if (data == null) return;
        synchronized (data) {
            plugin.pipeline().launch(data, System.currentTimeMillis(), plugin.serverTick(), type);
        }
    }
}
