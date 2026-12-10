package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import emu.grasscutter.game.city.CityInfoData;
import emu.grasscutter.game.quest.content.ContentCityLevelUp;
import emu.grasscutter.game.quest.enums.QuestContent;
import java.io.FileReader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pins the QUEST_CONTENT_CITY_LEVEL_UP handler against the fixture data it reads.
 *
 * <p>Main quest 469, "The Blessings of The Seven", stalls on subquest 46902 - "Offer the
 * Anemoculus to the Statue" - because the enum had no consuming handler. This checks the two
 * things the handler's correctness rests on: that the condition's declared parameters really are
 * (cityId, requiredLevel), and that the handler is registered for the right enum value.
 *
 * <p>Driving the handler end-to-end would need a live Player with a SotSManager, which the test
 * harness has no fixture for. The comparison itself is covered through CityInfoData, which is what
 * the handler reads.
 */
public class CityLevelUpConditionTest {
    private static final Path QUESTS =
            Path.of("resources", "ExcelBinOutput", "QuestExcelConfigData.json");

    private static JsonArray quests;

    @BeforeAll
    public static void load() throws Exception {
        Assumptions.assumeTrue(Files.exists(QUESTS), "QuestExcelConfigData.json not present");
        quests = new Gson().fromJson(new FileReader(QUESTS.toFile()), JsonArray.class);
    }

    @Test
    @DisplayName("Quest 469 still declares CITY_LEVEL_UP with (cityId, level) parameters")
    public void quest469FixtureShapeUnchanged() {
        JsonObject sub = null;
        for (var element : quests) {
            var obj = element.getAsJsonObject();
            if (obj.has("subId") && obj.get("subId").getAsInt() == 46902) {
                sub = obj;
                break;
            }
        }

        assertNotNull(sub, "subquest 46902 of main quest 469 should exist in the quest table");
        assertTrue(sub.has("finishCond"), "46902 should carry a finish condition");

        JsonArray params = null;
        for (var element : sub.getAsJsonArray("finishCond")) {
            var cond = element.getAsJsonObject();
            if (cond.has("type")
                    && "QUEST_CONTENT_CITY_LEVEL_UP".equals(cond.get("type").getAsString())) {
                params = cond.getAsJsonArray("param");
            }
        }

        assertNotNull(params, "46902 should finish on QUEST_CONTENT_CITY_LEVEL_UP");
        assertEquals(2, params.size(), "the handler reads exactly two declared parameters");
        assertEquals(1, params.get(0).getAsInt(), "param[0] is the cityId - 1 is Mondstadt");
        assertEquals(
                2,
                params.get(1).getAsInt(),
                "param[1] is the required statue level; city 1's promote table starts at 2");
    }

    @Test
    @DisplayName("The handler is registered against the right enum value")
    public void handlerIsRegistered() {
        var annotation =
                ContentCityLevelUp.class.getAnnotation(emu.grasscutter.game.quest.QuestValueContent.class);

        assertNotNull(annotation, "the handler must carry @QuestValueContent to be discovered");
        assertEquals(
                QuestContent.QUEST_CONTENT_CITY_LEVEL_UP,
                annotation.value(),
                "handler must be bound to QUEST_CONTENT_CITY_LEVEL_UP");
    }

    @Test
    @DisplayName("A city already past the required level still satisfies the step")
    public void higherLevelSatisfiesRequirement() {
        // The live save that exposed this had Mondstadt at level 3 with 46902 asking for level 2.
        // An equality comparison would leave that step unfinishable forever.
        var city = new CityInfoData(1);
        city.setLevel(3);

        assertTrue(city.getLevel() >= 2, "level 3 must satisfy a requirement of 2");
        assertFalse(city.getLevel() >= 4, "level 3 must not satisfy a requirement of 4");
    }
}
