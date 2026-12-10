package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SaveMainCoopReqOuterClass;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSaveMainCoopRsp;
import java.util.List;

/**
 * Records a save point the client has reached inside a Hangout Event.
 *
 * <p>This is what drives a hangout forwards: the steps of every hangout quest finish on a save point
 * and nothing else can raise that condition. Unhandled, the dialogue ran and the quest never moved.
 */
@Opcodes(PacketOpcodes.SaveMainCoopReq)
public class HandlerSaveMainCoopReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = SaveMainCoopReqOuterClass.SaveMainCoopReq.parseFrom(payload);
        var player = session.getPlayer();
        if (player == null) return;

        List<Integer> savePoints =
                player
                        .getMainCoopManager()
                        .savePoint(req.getId(), req.getSavePointId(), req.getSelfConfidence());

        session.send(new PacketSaveMainCoopRsp(req.getId(), savePoints));
    }
}
