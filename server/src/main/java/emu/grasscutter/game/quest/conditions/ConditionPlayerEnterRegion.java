package emu.grasscutter.game.quest.conditions;

import static emu.grasscutter.game.quest.enums.QuestCond.QUEST_COND_PLAYER_ENTER_REGION;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.QuestValueCond;

/**
 * "Start this quest when the player walks into region R of group G."
 *
 * <p>The enum has been sitting there as {@code QUEST_COND_PLAYER_ENTER_REGION(78) // missing} with
 * nothing consuming it, and 123 subquests across 83 main quests name it as their accept condition -
 * for 37 of those main quests it is the only thing standing between the player and the quest. They
 * are the quests that are supposed to begin the moment you step somewhere, so with no handler they
 * simply never appeared.
 *
 * <p>The declared parameters are (groupId, regionConfigId). Both are needed: a group holds several
 * regions, so the group alone does not say which one was entered. Only the group is in the lookup
 * key - {@link QuestData.QuestAcceptCondition#asKey()} keys on the first parameter - so by the time
 * this runs the group already matches and the region id is what is left to check.
 *
 * <p>The event is fired from {@link Player#onEnterRegion}, which already runs for every region the
 * player walks into. That path previously only advanced quests that were already active and waiting
 * on a trigger; an unstarted quest had nothing listening for it.
 */
@QuestValueCond(QUEST_COND_PLAYER_ENTER_REGION)
public class ConditionPlayerEnterRegion extends BaseCondition {

    @Override
    public boolean execute(
            Player owner,
            QuestData questData,
            QuestData.QuestAcceptCondition condition,
            String paramStr,
            int... params) {
        var declared = condition.getParam();
        if (declared == null || declared.length < 2) return false;
        // params carries (groupId, regionConfigId) as fired by onEnterRegion.
        if (params.length < 2) return false;

        return declared[0] == params[0] && declared[1] == params[1];
    }
}
