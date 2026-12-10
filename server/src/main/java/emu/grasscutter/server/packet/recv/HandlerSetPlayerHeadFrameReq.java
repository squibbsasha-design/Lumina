package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetPlayerHeadFrameReqOuterClass.SetPlayerHeadFrameReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSetPlayerHeadFrameRsp;

/**
 * Choosing the frame around the profile picture.
 *
 * <p>There was no handler for this at all, so picking a frame went unanswered and nothing changed.
 * The frame is stored beside the picture and travels in the same ProfilePicture the rest of the
 * game already sends, which is what puts it in front of other players too.
 */
@Opcodes(PacketOpcodes.SetPlayerHeadFrameReq)
public class HandlerSetPlayerHeadFrameReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = SetPlayerHeadFrameReq.parseFrom(payload);
        var player = session.getPlayer();
        int frame = req.getProfileFrameId();

        // Refuse a frame that is not in the table, but answer either way - an unanswered request
        // leaves the menu waiting on a reply that never comes.
        if (frame != 0 && !GameData.getProfileFrameDataMap().containsKey(frame)) {
            session.send(new PacketSetPlayerHeadFrameRsp(player, Retcode.RET_FAIL));
            return;
        }

        player.setHeadFrame(frame);
        session.send(new PacketSetPlayerHeadFrameRsp(player));
    }
}
