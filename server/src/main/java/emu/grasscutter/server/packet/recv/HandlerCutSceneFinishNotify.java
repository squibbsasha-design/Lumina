package emu.grasscutter.server.packet.recv;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;

/**
 * Completes the quest step a cutscene was playing for.
 *
 * <p>A step that waits on its own plot - {@code QUEST_CONTENT_FINISH_PLOT} naming the step itself -
 * is the game saying "watch this". Nothing on the server could ever satisfy one, because the only
 * thing that raises that condition is a quest finishing and announcing its own id, which such a step
 * is waiting to do. Every one of them had to be pushed by hand with quest_advance, the opening of
 * the game among them: Wanderer's Trail begins with exactly that step, so a new account stopped
 * before Paimon.
 *
 * <p>The client says when a cutscene has played, and this is that report. There is no table tying a
 * cutscene to a quest, so what it completes is the step the player is actually on.
 */
@Opcodes(PacketOpcodes.CutSceneFinishNotify)
public final class HandlerCutSceneFinishNotify extends PacketHandler {
    /** The cutscene id, for the log. */
    private static final int CUTSCENE_FIELD = 9;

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
