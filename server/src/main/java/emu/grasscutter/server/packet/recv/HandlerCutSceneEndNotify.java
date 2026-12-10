package emu.grasscutter.server.packet.recv;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;

/**
 * The other end-of-cutscene report, sent when a cutscene is skipped or closed rather than watched
 * through. It completes the same step for the same reason - see {@link HandlerCutSceneFinishNotify}.
 */
@Opcodes(PacketOpcodes.CutSceneEndNotify)
public final class HandlerCutSceneEndNotify extends PacketHandler {
    /** The cutscene id sits beside a retcode here. */
    private static final int CUTSCENE_FIELD = 11;

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var player = session.getPlayer();
        if (player == null) return;

        var fields = UnknownFieldSet.parseFrom(payload).asMap().get(CUTSCENE_FIELD);
        var cutsceneId =
                fields == null || fields.getVarintList().isEmpty()
                        ? 0
                        : fields.getVarintList().get(0).intValue();

        player.getQuestManager().finishWaitingPlotSteps(cutsceneId);
    }
}
