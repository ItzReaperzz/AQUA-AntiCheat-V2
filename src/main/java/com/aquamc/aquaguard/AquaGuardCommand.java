package com.aquamc.aquaguard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

public final class AquaGuardCommand implements CommandExecutor {

    private final AquaGuard plugin;

    public AquaGuardCommand(AquaGuard plugin) { this.plugin = plugin; }

    private static Component c(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(c("&b/aquaguard alerts &7- toggle your staff alerts"));
            sender.sendMessage(c("&b/aquaguard status &7- implemented, experimental and pending checks"));
            sender.sendMessage(c("&b/aquaguard stats &7- shadow hits per check since start"));
            sender.sendMessage(c("&b/aquaguard reload &7- reload config.yml and show warnings"));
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
            case "status" -> status(sender);
            case "stats" -> stats(sender);
            case "reload" -> {
                var warnings = plugin.reloadSettings();
                sender.sendMessage(c("&aAquaGuard config reloaded."));
                for (String w : warnings) sender.sendMessage(c("&e- " + w));
            }
            case "testalert" -> {
                String who = sender.getName();
                plugin.alerts().alert("&f" + who + " &7triggered a &btest alert", "**" + who + "** triggered a test alert");
                sender.sendMessage(c("&7Test alert sent."));
            }
            default -> sender.sendMessage(c("&cUnknown subcommand. Try /aquaguard"));
        }
        return true;
    }

    private void status(CommandSender sender) {
        sender.sendMessage(c("&bLag gate: &7" + plugin.lagGate().describe()));

        sender.sendMessage(c("&a== IMPLEMENTED / EXPERIMENTAL (running) =="));
        for (Roadmap.Entry e : Roadmap.ENTRIES) {
            if (e.status() != CheckStatus.IMPLEMENTED && e.status() != CheckStatus.EXPERIMENTAL) continue;
            CheckSettings s = plugin.checks().settings(e.implementedBy());
            String mode = s == null ? "?" : (s.enabled() ? s.mode().name().toLowerCase() : "disabled");
            sender.sendMessage(c("&f" + e.name() + " &8[" + e.status() + "] &7mode=" + mode
                    + (e.note().isEmpty() ? "" : " &8- " + e.note())));
        }

        sender.sendMessage(c("&e== PENDING (not built yet) =="));
        Map<Integer, Integer> perPhase = new java.util.TreeMap<>();
        for (Roadmap.Entry e : Roadmap.ENTRIES) {
            if (e.status() == CheckStatus.PENDING) perPhase.merge(e.phase(), 1, Integer::sum);
        }
        perPhase.forEach((ph, n) -> sender.sendMessage(c("&7Phase " + ph + ": " + n + " pending")));
        long nf = Roadmap.ENTRIES.stream().filter(e -> e.status() == CheckStatus.NOT_FEASIBLE).count();
        sender.sendMessage(c("&8Not feasible server-side: " + nf + " (see docs/DETECTIONS.md)"));

        sender.sendMessage(c("&7Config warnings: " + plugin.warnings().size()
                + " &7| internal errors: " + plugin.internalErrorCount()));
    }

    private void stats(CommandSender sender) {
        sender.sendMessage(c("&bShadow hits (logged only, not alerted):"));
        Map<String, Long> counts = plugin.violations().shadowCounts();
        if (counts.isEmpty()) sender.sendMessage(c("&7none yet"));
        counts.forEach((k, v) -> sender.sendMessage(c("&f" + k + "&7: " + v)));
        Map<String, Long> paused = plugin.violations().pausedChecks();
        paused.forEach((k, v) -> sender.sendMessage(c("&ePaused by circuit breaker: &b" + k)));
    }
}
