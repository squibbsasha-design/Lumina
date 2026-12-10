package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_CITY_LEVEL_UP;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;

/**
 * "The Statue of the Seven in this city has reached level N."
 *
 * <p>The enum has existed as {@code QUEST_CONTENT_CITY_LEVEL_UP(109) // missing, finish} with
 * nothing consuming it, while SotSManager.levelUpSotS already queues the event. Two subquests wait
 * on it, so both sat permanently unfinishable:
 *
 * <pre>
 * main 469  sub 46902  param [1, 2]  "Offer the Anemoculus to the Statue"
 * main 800  sub 80013  param [1, 3]
 * </pre>
 *
 * <p>The declared parameters are (cityId, requiredLevel). cityId 1 is Mondstadt in
 * CityConfigData - areas 1, 2, 3, 4 and 10, which are its statue areas - and city 1's
 * StatuePromote table defines levels 2 through 10, so a param of 2 or 3 is a level and not an
 * area or an item count.
 *
 * <p>The current level is read from the player rather than taken from the event, deliberately.
 * levelUpSotS fires with (cityId, areaId), so the runtime parameters carry no level at all;
 * comparing against params[1] would test an area id against a level. It also fires on every
 * oculus offered, not only on the offering that crosses a level boundary. Reading the stored level
 * is what ContentQuestStateEqual does with quest state for the same reason, and it means the
 * condition is also satisfied correctly when a quest is evaluated outside the event - at login, or
 * when the player is already past the required level.
 *
 * <p>The comparison is >= rather than ==. A player whose Mondstadt statue is already level 3 must
 * still satisfy a step asking for level 2; requiring equality would leave that step unfinishable
 * forever, which is the exact state a live save was found in.
 */
@QuestValueContent(QUEST_CONTENT_CITY_LEVEL_UP)
public class ContentCityLevelUp extends BaseContent {

    @Override
    public boolean execute(
            GameQuest quest, QuestData.QuestContentCondition condition, String paramStr, int... params) {
        var declared = condition.getParam();
        if (declared == null || declared.length < 2) {
            return false;
        }

        var cityId = declared[0];
        var requiredLevel = declared[1];
        if (cityId <= 0 || requiredLevel <= 0) {
            return false;
        }

        // getCityInfo creates a default entry rather than returning null, so an untouched city
        // reports its starting level and simply fails the comparison.
        var cityInfo = quest.getOwner().getSotsManager().getCityInfo(cityId);

        return cityInfo != null && cityInfo.getLevel() >= requiredLevel;
    }
}
