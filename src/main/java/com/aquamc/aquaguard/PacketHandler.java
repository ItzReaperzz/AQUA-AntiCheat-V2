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
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;
import org.bukkit.entity.Player;

/**
 * Turns raw packets into an ordered list of Actions per client tick. When the client's tick-end marker
 * arrives (modern Java clients only), the finished tick is handed to the checks.
 */
public final class PacketHandler extends SimplePacketListenerAbstract {

    private final AquaGuard plugin;

    public PacketHandler(AquaGuard plugin) {
        super(PacketListenerPriority.LOW);
        this.plugin = plugin;
    }

    @Override
    public void onPacketPlayReceive(PacketPlayReceiveEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;

        PacketTypeCommon type = event.getPacketType();
        PlayerData data = plugin.dataFor(player);
        long now = System.currentTimeMillis();

        if (type == PacketType.Play.Client.ANIMATION) {
            data.record(new Action(Action.Type.SWING, -1, now));

        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity w = new WrapperPlayClientInteractEntity(event);
            if (w.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                data.record(new Action(Action.Type.ATTACK, -1, now));
            }

        } else if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            WrapperPlayClientHeldItemChange w = new WrapperPlayClientHeldItemChange(event);
            data.record(new Action(Action.Type.SLOT, w.getSlot(), now));

        } else if (type == PacketType.Play.Client.USE_ITEM) {
            WrapperPlayClientUseItem w = new WrapperPlayClientUseItem(event);
            int slot = w.getHand() == InteractionHand.MAIN_HAND ? data.currentSlot() : -1; // off-hand item unknown
            data.noteThrowUse(now);
            data.record(new Action(Action.Type.USE_ITEM, slot, now));

        } else if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying w = new WrapperPlayClientPlayerFlying(event);
            double y = w.hasPositionChanged() ? w.getLocation().getY() : 0;
            data.onMove(w.hasPositionChanged(), y, w.isOnGround());

        } else if (type == PacketType.Play.Client.CLIENT_TICK_END) {
            data.modern = event.getUser().getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_2);
            TickContext ctx = data.endTick(now);
            boolean ok = !data.bypass && data.tickTrusted() && plugin.lagGate().ok(data);
            // Always run so throw uses get evaluated; checks themselves ignore the tick when ok == false.
            plugin.checks().run(data, ctx, now, ok);
        }
    }
}
