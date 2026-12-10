package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ClientSetGameTimeReqOuterClass.ClientSetGameTimeReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketClientSetGameTimeRsp;

/**
 * The clock in the pause menu.
 *
 * <p>7.0 sends ClientSetGameTimeReq (7024); this server only ever handled ChangeGameTimeReq (24374),
 * the older packet, so Confirm arrived at a server with nothing listening and the time never moved.
 */
@Opcodes(PacketOpcodes.ClientSetGameTimeReq)
public class HandlerClientSetGameTimeReq extends PacketHandler {
    /** Minutes in a day; the time the client asks for is a point inside one. */
    private static final int MINUTES_PER_DAY = 1440;

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = ClientSetGameTimeReq.parseFrom(payload);
        var player = session.getPlayer();
        var world = player.getWorld();

        Grasscutter.getLogger()
                .info(
                        "Clock: player {} asked for {} (client time {}, force {})",
                        player.getUid(),
                        req.getGameTime(),
                        req.getClientGameTime(),
                        req.getIsForceSet());

        if (world == null) {
            session.send(
                    new PacketClientSetGameTimeRsp(
                            player, req.getGameTime(), req.getClientGameTime(), Retcode.RET_FAIL));
            return;
        }

        // The client counts in minutes elapsed since the world began, not minutes into the day -
        // it asked for 8523 while sitting at 8468, which is day five, 22:03, an hour ahead of the
        // 21:08 it was showing. changeTime wants those two parts separately: a time of day, and how
        // many whole days to add on top.
        var requested = req.getGameTime();
        var targetTimeOfDay = requested % MINUTES_PER_DAY;
        var daysAhead =
                (int) Math.max(0, (requested / MINUTES_PER_DAY)
                        - (world.getTotalGameTimeMinutes() / MINUTES_PER_DAY));

        var before = world.getGameTime();
        world.changeTime(targetTimeOfDay, daysAhead);
        var applied = world.getGameTime() == targetTimeOfDay;

        Grasscutter.getLogger()
                .info(
                        "Clock: {} -> time of day {} plus {} day(s); world was {} now {}",
                        requested, targetTimeOfDay, daysAhead, before, world.getGameTime());

        // Answer in the units the question was asked in: minutes since the world began, not
        // minutes into the day. Replying 1371 to a request for 8571 is the same mix-up that made
        // the request itself look invalid, and the menu cannot reconcile the two.
        session.send(
                new PacketClientSetGameTimeRsp(
                        player,
                        (int) world.getTotalGameTimeMinutes(),
                        req.getClientGameTime(),
                        applied ? Retcode.RET_SUCC : Retcode.RET_FAIL));

        // Push the new time straight away. The world only syncs its clock every ten seconds, so
        // without this the menu finishes its animation with nothing to land on and stalls.
        player.sendPacket(new emu.grasscutter.server.packet.send.PacketPlayerGameTimeNotify(player));


    }
}
