package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.giving.GivingData;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ItemGivingReqOuterClass.ItemGivingReq;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketItemGivingRsp;
import emu.grasscutter.server.packet.send.PacketItemGivingRsp.Mode;
import java.util.*;

/**
 * Hands items to an NPC that asked for them - Xiangling's cook-off, and every other "give her the
 * ingredient" step.
 *
 * <p>The whole body of this handler used to be commented out, so the request was parsed and then
 * dropped: no reply of any kind went back, and pressing Give did nothing at all. It could not be
 * simply uncommented, because it was written against a proto this version does not have. The 7.0
 * ItemGivingReq carries exactly two fields:
 *
 * <pre>
 * repeated ItemParam item_param_list = 6;
 * map&lt;uint64, uint32&gt; item_guid_count_map = 8;
 * </pre>
 *
 * <p>There is no giving id and no giving type. The old code branched on {@code getItemGivingType()}
 * and keyed everything off {@code getGivingId()}; the first does not compile and the second would
 * have read a field the client never sends, so every lookup would have missed on id 0.
 *
 * <p>So the giving action is resolved from the server's own state instead. The player's active
 * giving actions are known - a quest step registers one when it starts - and the items just offered
 * are matched against each candidate's requirements. That is what the client is relying on anyway:
 * it knows it is talking to an NPC with one open request, so it only sends the goods.
 */
@Opcodes(PacketOpcodes.ItemGivingReq)
public final class HandlerItemGivingReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = ItemGivingReq.parseFrom(payload);
        var player = session.getPlayer();
        var inventory = player.getInventory();
        var questManager = player.getQuestManager();
        var items = req.getItemParamListList();

        if (items.isEmpty()) {
            player.sendPacket(new PacketItemGivingRsp());
            return;
        }

        // Only actions that are still open can be satisfied; a finished one must not pay out twice.
        var candidates =
                player.getPlayerProgress().getItemGivings().values().stream()
                        .filter(record -> !record.isFinished())
                        .map(record -> GameData.getGivingDataMap().get(record.getGivingId()))
                        .filter(Objects::nonNull)
                        .toList();

        if (candidates.isEmpty()) {
            Grasscutter.getLogger()
                    .debug("Item giving offered {} items with no giving action active.", items.size());
            player.sendPacket(new PacketItemGivingRsp());
            return;
        }

        for (var data : candidates) {
            switch (data.getGivingMethod()) {
                case GIVING_METHOD_EXACT -> {
                    // Every listed item is required, and the player has to actually hold them.
                    if (!this.offersAll(items, data) || !inventory.hasAllItems(items)) continue;

                    if (data.isRemoveItem()) inventory.removeItems(items);

                    player.sendPacket(new PacketItemGivingRsp(data.getId(), Mode.EXACT_SUCCESS));
                    questManager.removeGivingItemAction(data.getId());
                    questManager.queueEvent(QuestContent.QUEST_CONTENT_FINISH_ITEM_GIVING, data.getId(), 0);
                    questManager.queueEvent(QuestCond.QUEST_COND_ITEM_GIVING_FINISHED, data.getId(), 0);
                    return;
                }
                case GIVING_METHOD_GROUP, GIVING_METHOD_VAGUE_GROUP -> {
                    var matched = this.matchGroup(items, data);
                    if (matched == 0) continue;

                    if (data.isRemoveItem()) inventory.removeItems(items);

                    player.sendPacket(new PacketItemGivingRsp(matched, Mode.GROUP_SUCCESS));
                    questManager.markCompleted(data.getId());
                    questManager.queueEvent(
                            QuestContent.QUEST_CONTENT_FINISH_ITEM_GIVING, data.getId(), matched);
                    questManager.queueEvent(QuestCond.QUEST_COND_ITEM_GIVING_FINISHED, data.getId(), matched);
                    return;
                }
                default -> {}
            }
        }

        // Nothing matched - the wrong thing was offered. The client puts the items back.
        player.sendPacket(new PacketItemGivingRsp());
    }

    /** Whether the offer covers every item the action asks for, in at least the amount asked. */
    private boolean offersAll(List<ItemParam> offered, GivingData data) {
        var required = data.getExactItems();
        if (required == null || required.isEmpty()) return false;

        var offeredCounts = new HashMap<Integer, Integer>();
        offered.forEach(p -> offeredCounts.merge(p.getItemId(), p.getCount(), Integer::sum));

        return required.stream()
                .allMatch(need -> offeredCounts.getOrDefault(need.getItemId(), 0) >= need.getCount());
    }

    /**
     * The giving group one of the offered items belongs to, or 0 if none do.
     *
     * <p>A group action accepts any member of the group - "bring me some kind of meat" - so the
     * first item that lands in one settles it.
     */
    private int matchGroup(List<ItemParam> offered, GivingData data) {
        var groupIds = data.getGivingGroupIds();
        if (groupIds == null) return 0;

        for (var groupId : groupIds) {
            var group = GameData.getGivingGroupDataMap().get(groupId.intValue());
            if (group == null || group.getItemIds() == null) continue;

            for (var param : offered) {
                if (group.getItemIds().contains(param.getItemId())) return group.getId();
            }
        }
        return 0;
    }
}
