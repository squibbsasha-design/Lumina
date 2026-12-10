package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.codex.CodexAnimalData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.QueryCodexMonsterBeKilledNumRspOuterClass.QueryCodexMonsterBeKilledNumRsp;
import java.util.List;

public class PacketQueryCodexMonsterBeKilledNumRsp extends BasePacket {

    public PacketQueryCodexMonsterBeKilledNumRsp(Player player, List<Integer> codexList) {
        super(PacketOpcodes.QueryCodexMonsterBeKilledNumRsp);
        QueryCodexMonsterBeKilledNumRsp.Builder proto = QueryCodexMonsterBeKilledNumRsp.newBuilder();

        var counts = player.getCodex().getUnlockedAnimal();

        codexList.forEach(
                codexId -> {
                    var seen = counts.get(codexId);
                    if (seen == null) return;

                    // The counts go back too. The reply carried the ids alone - the question the
                    // client asked was how many of each it had defeated, and the handbook showed a
                    // creature it had met with nothing next to it. The two count lists run parallel
                    // to the id list, so each id has to push a number onto both.
                    //
                    // Each creature is counted one way only, kills or captures, decided by its own
                    // codex row; the other list takes a zero. The 7.0 dump has these two fields
                    // under scrambled names - the defeat count is the earlier of the pair, which is
                    // what the request is named after. A creature counted the other way would show
                    // its total in the wrong column, never a wrong total.
                    var animal = GameData.getCodexAnimalDataMap().get(codexId);
                    var captured =
                            animal != null
                                    && animal.getCountType() == CodexAnimalData.CountType.CODEX_COUNT_TYPE_CAPTURE;

                    proto
                            .addCodexIdList(codexId)
                            .addPhdcolpgnbi(captured ? 0 : seen)
                            .addDnicbjiekbm(captured ? seen : 0);
                });

        this.setData(proto);
    }
}
