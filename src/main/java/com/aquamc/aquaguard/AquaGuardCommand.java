package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

public final class AquaGuardCommand implements CommandExecutor {

    private final AquaGuard plugin;

    public AquaGuardCommand(AquaGuard plugin) {
        this.plugin = plugin;
    }

    private static Component c(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(c("&b/aquaguard alerts &7- toggle your alerts"));
            sender.sendMessage(c("&b/aquaguard status &7- checks, lag gate, paused checks"));
            sender.sendMessage(c("&b/aquaguard reload &7- reload config.yml"));
            sender.sendMessage(c("&b/aquaguard testalert &7- send a test alert (in-game + Discord)"));
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "alerts" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(c("&cOnly players can toggle alerts."));
                    return true;
                }
                boolean on = plugin.alerts().toggle(p.getUniqueId());
                sender.sendMessage(c("&bAquaGuard alerts: " + (on ? "&aON" : "&cOFF")));
            }
            case "reload" -> {
                plugin.reloadConfig();
                plugin.checks().reload();
                plugin.lagGate().reload();
                sender.sendMessage(c("&aAquaGuard config reloaded."));
            }
            case "status" -> {
                sender.sendMessage(c("&bLag gate: &7" + plugin.lagGate().describe()));
                for (Check chk : plugin.checks().all()) {
                    sender.sendMessage(c("&8- &f" + chk.name() + " &7enabled=" + plugin.checks().enabled(chk)
                            + " mode=" + plugin.checks().mode(chk) + " punishable=" + plugin.checks().punishable(chk)));
                }
                Map<String, Long> paused = plugin.violations().pausedChecks();
                if (paused.isEmpty()) {
                    sender.sendMessage(c("&7No checks are paused by the circuit breaker."));
                } else {
                    long now = System.currentTimeMillis();
                    paused.forEach((k, v) -> sender.sendMessage(
                            c("&ePaused: &b" + k + " &7for another " + Math.max(1, (v - now) / 60000) + " min")));
                }
            }
            case "testalert" -> {
                String who = sender.getName();
                plugin.alerts().alert("&f" + who + " &7triggered a &btest alert", "**" + who + "** triggered a test alert");
                sender.sendMessage(c("&7Test alert sent."));
            }
            default -> sender.sendMessage(c("&cUnknown subcommand."));
        }
        return true;
    }
}
