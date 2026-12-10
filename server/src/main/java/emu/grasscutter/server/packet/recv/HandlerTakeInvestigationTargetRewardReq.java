package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeInvestigationTargetRewardReqOuterClass.TakeInvestigationTargetRewardReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketTakeInvestigationTargetRewardRsp;

/** Claim a persisted Renewed sandbox Handbook reward once. */
@Opcodes(PacketOpcodes.TakeInvestigationTargetRewardReq)
public class HandlerTakeInvestigationTargetRewardReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = TakeInvestigationTargetRewardReq.parseFrom(payload);

        session.send(new PacketTakeInvestigationTargetRewardRsp(req.getQuestId(), (session.getPlayer().getInvestigationManager().takeInvestigationTargetReward(req.getQuestId()) ? Retcode.RET_SUCC : Retcode.RET_FAIL)));
    }
}
