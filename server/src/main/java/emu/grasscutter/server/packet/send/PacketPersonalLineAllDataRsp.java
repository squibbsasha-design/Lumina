package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.LockedPersonallineDataOuterClass.LockedPersonallineData;
import emu.grasscutter.net.proto.PersonalLineAllDataRspOuterClass;
import java.util.ArrayList;

public class PacketPersonalLineAllDataRsp extends BasePacket {

    public PacketPersonalLineAllDataRsp(Player player) {
        super(PacketOpcodes.PersonalLineAllDataRsp);

        var proto = PersonalLineAllDataRspOuterClass.PersonalLineAllDataRsp.newBuilder();
        var questManager = player.getQuestManager();

        var available = new ArrayList<Integer>();

        GameData.getPersonalLineDataMap()
                .values()
                .forEach(
                        line -> {
                            // Already opened - the client learns about those from the quests themselves.
                            if (player.getPersonalLineList().contains(line.getId())) return;

                            var blocker = 0;
                            if (line.getPreQuestId() != null) {
                                for (var preQuest : line.getPreQuestId()) {
                                    var quest = questManager.getQuestById(preQuest);
                                    if (quest == null || quest.getState() != QuestState.QUEST_STATE_FINISHED) {
                                        blocker = preQuest;
                                        break;
                                    }
                                }
                            }

                            if (blocker == 0) {
                                available.add(line.getId());
                                return;
                            }

                            proto.addLockedPersonalLineList(
                                    LockedPersonallineData.newBuilder()
                                            .setPersonalLineId(line.getId())
                                            .setLockReason(LockedPersonallineData.LockReason.QUEST)
                                            .setQuestParam(
                                                    LockedPersonallineData._QuestParam.newBuilder()
                                                            .setChapterId(line.getChapterId())
                                                            .setQuestId(blocker))
                                            .build());
                        });

        // Fields 7, 11 and 15 are three unnamed `repeated uint32` lists in the 7.0 dump; one is the
        // "can be unlocked" list the Story Quest tab reads, and nothing distinguishes them - each
        // symbol appears in this message only, so there is nothing to vote against. Field 7 is used
        // while the Story Key fields below are being settled, so only one thing changes at a time.
        proto.addAllCLDEEBFDGDH(available);

        // Both numeric fields carry the key count. The 7.0 dump names neither: this file inherited
        // "field 10 is the key count, field 8 is today's finished commissions" from an older version,
        // and if those are the wrong way round the client reads no Story Keys at all - which is
        // exactly what a story quest showing a blocked strip with a Story Key "?" would mean. The
        // cost of filling both is that the commission counter may read the key count instead, which
        // is a number on a tooltip; the cost of guessing wrong is a story quest that cannot be
        // opened.
        var keys = player.getLegendaryKey();
        proto.setLegendaryKeyCount(keys);
        proto.setCurFinishedDailyTaskCount(keys);

        emu.grasscutter.Grasscutter.getLogger()
                .info(
                        "[StoryQuest] PersonalLineAllDataRsp: {} unlockable line(s), {} Story Key(s) in both"
                                + " candidate fields.",
                        available.size(),
                        keys);

        this.setData(proto);
    }
}
