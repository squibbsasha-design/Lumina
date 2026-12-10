package emu.grasscutter.game.achievement;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.achievement.AchievementData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.proto.AchievementOuterClass.Achievement.Status;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Advances achievements as the player plays.
 *
 * <p>The achievement data ships a trigger per achievement, but nothing ever fired them - every
 * achievement sat at zero unless granted by hand with /am. This wires up the triggers whose events
 * the server already knows about, which is most of the quest ones plus chests, fishing, materials,
 * areas and statue levels. The remaining types (Lua group notifies, combat configs, co-op, GCG and
 * the rest) are left alone rather than guessed at.
 *
 * <p>Every lookup goes through an index built once from the resource set, so an event costs a map
 * lookup rather than a walk over all 2,002 achievements.
 */
public final class AchievementTriggers {
    private static volatile boolean indexed = false;

    /** Achievements that watch one id: quest, chest gadget, material, area. */
    private static final Map<WatcherTriggerType, Map<Integer, List<AchievementData>>> byId =
            new HashMap<>();

    /** Achievements of a type that carry no id worth indexing (fishing, statue levels). */
    private static final Map<WatcherTriggerType, List<AchievementData>> byType = new HashMap<>();

    private AchievementTriggers() {}

    private static synchronized void index() {
        if (indexed) return;

        for (var data : GameData.getAchievementDataMap().values()) {
            if (!data.isUsed() || data.getTriggerConfig() == null) continue;

            var type = data.getTriggerConfig().getTriggerType();
            if (type == null) continue;

            switch (type) {
                case TRIGGER_FINISH_QUEST_AND,
                        TRIGGER_FINISH_QUEST_OR,
                        TRIGGER_FINISH_PARENT_QUEST_AND,
                        TRIGGER_FINISH_PARENT_QUEST_OR,
                        TRIGGER_OPEN_WORLD_CHEST,
                        TRIGGER_OBTAIN_MATERIAL_NUM,
                        TRIGGER_UNLOCK_AREA -> {
                    var perId = byId.computeIfAbsent(type, t -> new HashMap<>());
                    for (int id : params(data, 0)) {
                        perId.computeIfAbsent(id, i -> new ArrayList<>()).add(data);
                    }
                }
                case TRIGGER_FISHING_SUCC_NUM, TRIGGER_CITY_LEVEL_UP ->
                        byType.computeIfAbsent(type, t -> new ArrayList<>()).add(data);
                default -> {}
            }
        }

        indexed = true;
        Grasscutter.getLogger()
                .debug(
                        "Achievement triggers indexed: {} id-keyed types, {} plain types.",
                        byId.size(),
                        byType.size());
    }

    /** The ids in one trigger parameter. The data separates them with ';' or ','. */
    private static int[] params(AchievementData data, int index) {
        var list = data.getTriggerConfig().getParamList();
        if (list == null || list.length <= index || list[index] == null || list[index].isBlank()) {
            return new int[0];
        }

        return Arrays.stream(list[index].split("[;,]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .mapToInt(
                        s -> {
                            try {
                                return Integer.parseInt(s);
                            } catch (NumberFormatException e) {
                                return -1;
                            }
                        })
                .filter(i -> i > 0)
                .toArray();
    }

    private static List<AchievementData> watching(WatcherTriggerType type, int id) {
        index();
        return byId.getOrDefault(type, Map.of()).getOrDefault(id, List.of());
    }

    private static List<AchievementData> watching(WatcherTriggerType type) {
        index();
        return byType.getOrDefault(type, List.of());
    }

    /** Adds to an achievement's progress, stopping at its total. */
    private static void advance(Player player, AchievementData data, int delta) {
        if (delta <= 0) return;

        var achievements = player.getAchievements();
        if (achievements == null) return;

        var achievement = achievements.getAchievement(data.getId());
        if (achievement == null || achievement.getStatus() != Status.UNFINISHED) return;

        var target = achievement.getTotalProgress();
        var next = Math.min(target <= 0 ? delta : target, achievement.getCurProgress() + delta);
        if (next != achievement.getCurProgress()) {
            achievements.progress(data.getId(), next);
        }
    }

    private static boolean complete(Player player, AchievementData data) {
        var achievements = player.getAchievements();
        if (achievements == null || achievements.isFinished(data.getId())) return false;

        achievements.grant(data.getId());
        return true;
    }

    private static boolean subQuestFinished(Player player, int subQuestId) {
        var quest = player.getQuestManager().getQuestById(subQuestId);
        return quest != null && quest.getState() == QuestState.QUEST_STATE_FINISHED;
    }

    private static boolean mainQuestFinished(Player player, int mainQuestId) {
        var quest = player.getQuestManager().getMainQuestById(mainQuestId);
        return quest != null && quest.isFinished();
    }

    // ---- events -------------------------------------------------------------------------------

    public static void onQuestFinished(Player player, int subQuestId) {
        for (var data : watching(WatcherTriggerType.TRIGGER_FINISH_QUEST_OR, subQuestId)) {
            complete(player, data);
        }
        for (var data : watching(WatcherTriggerType.TRIGGER_FINISH_QUEST_AND, subQuestId)) {
            if (Arrays.stream(params(data, 0)).allMatch(id -> subQuestFinished(player, id))) {
                complete(player, data);
            }
        }
    }

    public static void onMainQuestFinished(Player player, int mainQuestId) {
        for (var data : watching(WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_OR, mainQuestId)) {
            complete(player, data);
        }
        for (var data : watching(WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_AND, mainQuestId)) {
            if (Arrays.stream(params(data, 0)).allMatch(id -> mainQuestFinished(player, id))) {
                complete(player, data);
            }
        }
    }

    public static void onChestOpened(Player player, int gadgetId) {
        for (var data : watching(WatcherTriggerType.TRIGGER_OPEN_WORLD_CHEST, gadgetId)) {
            advance(player, data, 1);
        }
    }

    public static void onMaterialObtained(Player player, int itemId, int count) {
        for (var data : watching(WatcherTriggerType.TRIGGER_OBTAIN_MATERIAL_NUM, itemId)) {
            advance(player, data, count);
        }
    }

    public static void onFishCaught(Player player) {
        for (var data : watching(WatcherTriggerType.TRIGGER_FISHING_SUCC_NUM)) {
            advance(player, data, 1);
        }
    }

    /** These ask for a whole set of areas, so the player's unlocked set decides it. */
    public static void onAreaUnlocked(Player player, int areaId) {
        var unlocked = new HashSet<Integer>();
        var areas = player.getUnlockedSceneAreas();
        if (areas != null) areas.values().forEach(unlocked::addAll);
        unlocked.add(areaId);

        for (var data : watching(WatcherTriggerType.TRIGGER_UNLOCK_AREA, areaId)) {
            var wanted = params(data, 0);
            if (wanted.length > 0 && Arrays.stream(wanted).allMatch(unlocked::contains)) {
                complete(player, data);
            }
        }
    }

    /** param 0 is the city, param 1 the statue level it wants. */
    public static void onCityLevelUp(Player player, int cityId, int level) {
        for (var data : watching(WatcherTriggerType.TRIGGER_CITY_LEVEL_UP)) {
            var city = params(data, 0);
            var wanted = params(data, 1);
            if (city.length == 1 && city[0] == cityId && wanted.length == 1 && level >= wanted[0]) {
                complete(player, data);
            }
        }
    }

    // ---- backfill -----------------------------------------------------------------------------

    private static final List<WatcherTriggerType> QUEST_TRIGGERS =
            List.of(
                    WatcherTriggerType.TRIGGER_FINISH_QUEST_AND,
                    WatcherTriggerType.TRIGGER_FINISH_QUEST_OR,
                    WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_AND,
                    WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_OR);

    /**
     * Credits the achievements a player has already earned.
     *
     * <p>The triggers above only fire as things happen, so a save made before they existed shows
     * nothing at all, however much of the game is behind the player - which is every save on a server
     * where quests were finished with commands. This reads the finished state out of the save instead
     * and puts each achievement where it should already be.
     *
     * <p>It works from absolute state and never adds to a counter, so running it at every login
     * credits the same achievement once rather than walking its progress upwards.
     *
     * @return how many achievements changed.
     */
    public static int backfill(Player player) {
        index();

        var achievements = player.getAchievements();
        if (achievements == null) return 0;

        achievements.beginBulk();
        try {
            return backfillQuests(player) + backfillAreas(player) + backfillCityLevels(player);
        } catch (Exception e) {
            Grasscutter.getLogger().warn("Could not credit earned achievements: {}", e.getMessage());
            return 0;
        } finally {
            achievements.endBulk();
        }
    }

    private static int backfillQuests(Player player) {
        var changed = 0;

        for (var type : QUEST_TRIGGERS) {
            var wantsAll =
                    type == WatcherTriggerType.TRIGGER_FINISH_QUEST_AND
                            || type == WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_AND;
            var wantsMain =
                    type == WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_AND
                            || type == WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_OR;

            for (var data : distinct(type)) {
                var wanted = params(data, 0);
                if (wanted.length == 0) continue;

                var finished = 0;
                for (var id : wanted) {
                    if (wantsMain ? mainQuestFinished(player, id) : subQuestFinished(player, id)) {
                        finished++;
                    }
                }

                if (finished == 0) continue;

                if (!wantsAll || finished == wanted.length) {
                    if (complete(player, data)) changed++;
                } else if (raiseProgress(player, data, finished)) {
                    changed++;
                }
            }
        }

        return changed;
    }

    /** Areas are asked for as a set, so the player's unlocked set answers it outright. */
    private static int backfillAreas(Player player) {
        var unlocked = new HashSet<Integer>();
        var areas = player.getUnlockedSceneAreas();
        if (areas != null) areas.values().forEach(unlocked::addAll);
        if (unlocked.isEmpty()) return 0;

        var changed = 0;
        for (var data : distinct(WatcherTriggerType.TRIGGER_UNLOCK_AREA)) {
            var wanted = params(data, 0);
            if (wanted.length > 0 && Arrays.stream(wanted).allMatch(unlocked::contains)) {
                if (complete(player, data)) changed++;
            }
        }

        return changed;
    }

    private static int backfillCityLevels(Player player) {
        var cities = player.getCityInfoData();
        if (cities == null || cities.isEmpty()) return 0;

        var changed = 0;
        for (var data : watching(WatcherTriggerType.TRIGGER_CITY_LEVEL_UP)) {
            var city = params(data, 0);
            var wanted = params(data, 1);
            if (city.length != 1 || wanted.length != 1) continue;

            var info = cities.get(city[0]);
            if (info != null && info.getLevel() >= wanted[0] && complete(player, data)) changed++;
        }

        return changed;
    }

    /**
     * Raises a part-done counter, never as far as completing it - the achievement itself is only
     * credited when its own condition is met, not because a count happened to reach the total.
     */
    private static boolean raiseProgress(Player player, AchievementData data, int progress) {
        var achievements = player.getAchievements();
        var achievement = achievements.getAchievement(data.getId());
        if (achievement == null || achievement.getStatus() != Status.UNFINISHED) return false;

        var total = achievement.getTotalProgress();
        if (total <= 1) return false; // nothing partial to show: it is done or it is not

        var next = Math.min(progress, total - 1);
        if (next <= achievement.getCurProgress()) return false;

        achievements.progress(data.getId(), next);
        return true;
    }

    /** Every achievement of a type, each once, however many ids it watches. */
    private static Set<AchievementData> distinct(WatcherTriggerType type) {
        index();

        Set<AchievementData> out = new HashSet<>();
        byId.getOrDefault(type, Map.of()).values().forEach(out::addAll);
        return out;
    }

    /** Counts how many achievements each wired trigger type watches, for the console command. */
    public static Map<String, Integer> coverage() {
        index();
        Map<String, Integer> out = new HashMap<>();
        byId.forEach(
                (type, perId) -> {
                    Set<AchievementData> distinct = new HashSet<>();
                    perId.values().forEach(distinct::addAll);
                    out.put(type.name(), distinct.size());
                });
        byType.forEach((type, list) -> out.put(type.name(), list.size()));
        return out;
    }
}
