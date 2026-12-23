package com.aquamc.aquaguard;

import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.SimplePacketListenerAbstract;
import com.github.retrooper.packetevents.event.simple.PacketPlayReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;
import org.bukkit.entity.Player;

/**
 * Translates raw client packets into pipeline calls. The client version is read from EVERY packet, not only from
 * tick markers, so a client that suppresses markers is still recognised as modern (and therefore checked).
 * Every packet is guarded. Not compiled in this sandbox (plugin glue).
 */
public final class PacketHandler extends SimplePacketListenerAbstract {

    private final AquaGuard plugin;

    public PacketHandler(AquaGuard plugin) {
        super(PacketListenerPriority.LOW);
        this.plugin = plugin;
    }

    @Override
    public void onPacketPlayReceive(PacketPlayReceiveEvent event) {
        try {
            handle(event);
        } catch (Throwable t) {
            plugin.recordInternalError("packet", t);
        }
    }

    private void handle(PacketPlayReceiveEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;

        PacketTypeCommon type = event.getPacketType();
        long now = System.currentTimeMillis();
        PlayerData data = plugin.dataFor(player);
        Pipeline pipe = plugin.pipeline();

        synchronized (data) {
            data.modern = event.getUser().getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_2);
            pipe.packet(data, now);

            if (type == PacketType.Play.Client.ANIMATION) {
                pipe.action(data, new Action(Action.Type.SWING, -1, now));

            } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
                WrapperPlayClientInteractEntity w = new WrapperPlayClientInteractEntity(event);
                if (w.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                    pipe.action(data, new Action(Action.Type.ATTACK, -1, now));
                }

            } else if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
                WrapperPlayClientHeldItemChange w = new WrapperPlayClientHeldItemChange(event);
                pipe.action(data, new Action(Action.Type.SLOT, w.getSlot(), now));

            } else if (type == PacketType.Play.Client.USE_ITEM) {
                WrapperPlayClientUseItem w = new WrapperPlayClientUseItem(event);
                int slot = w.getHand() == InteractionHand.MAIN_HAND ? data.currentSlot() : -1;
                pipe.use(data, now, slot);

            } else if (type == PacketType.Play.Client.PLAYER_DIGGING) {
                WrapperPlayClientPlayerDigging w = new WrapperPlayClientPlayerDigging(event);
                if (w.getAction() == com.github.retrooper.packetevents.protocol.player.DiggingAction.RELEASE_USE_ITEM) {
                    pipe.release(data, now);
                }

            } else if (WrapperPlayClientPlayerFlying.isFlying(type)) {
                WrapperPlayClientPlayerFlying w = new WrapperPlayClientPlayerFlying(event);
                boolean hasPos = w.hasPositionChanged();
                var loc = w.getLocation();
                double x = 0, y = 0, z = 0;
                if (hasPos) {
                    x = loc.getX();
                    y = loc.getY();
                    z = loc.getZ();
                    if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                        pipe.invalid(data, "non-finite position");
                    }
                }
                if (w.hasRotationChanged() && Math.abs(loc.getPitch()) > 90.0001) {
                    pipe.invalid(data, "pitch " + loc.getPitch() + " beyond +-90");
                }
                pipe.move(data, now, hasPos, x, y, z, w.isOnGround());

            } else if (type == PacketType.Play.Client.CLIENT_TICK_END) {
                pipe.tickEnd(data, now, plugin.lagGate());
            }
        }
    }
}
