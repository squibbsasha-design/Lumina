package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_MAIN_COOP_ENTER_SAVE_POINT;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;

/**
 * Finishes a Hangout Event step when the client reports the save point it waits on.
 *
 * <p>Every step of every hangout finishes on this condition and nothing implemented it, so no
 * hangout step could ever complete however far the dialogue got. The parameters are the hangout's
 * chapter and the save point within it.
 */
@QuestValueContent(QUEST_CONTENT_MAIN_COOP_ENTER_SAVE_POINT)
public class ContentMainCoopEnterSavePoint extends BaseContent {

    @Override
    public boolean execute(
            GameQuest quest, QuestData.QuestContentCondition condition, String paramStr, int... params) {
        if (params.length < 2) return false;

        return condition.getParam()[0] == params[0] && condition.getParam()[1] == params[1];
    }
}
