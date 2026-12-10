package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeInvestigationRewardReqOuterClass.TakeInvestigationRewardReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketTakeInvestigationRewardRsp;

/** Claim a persisted Renewed sandbox Handbook reward once. */
@Opcodes(PacketOpcodes.TakeInvestigationRewardReq)
public class HandlerTakeInvestigationRewardReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = TakeInvestigationRewardReq.parseFrom(payload);

        session.send(new PacketTakeInvestigationRewardRsp(req.getId(), (session.getPlayer().getInvestigationManager().takeInvestigationReward(req.getId()) ? Retcode.RET_SUCC : Retcode.RET_FAIL)));
    }
}
