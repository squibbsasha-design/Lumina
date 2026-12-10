package emu.grasscutter.game.dungeons.fallback;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.config.Configuration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps a quest moving inside a dungeon this resource set has no scripts for.
 *
 * <p>31 of the 160 dungeons quests send the player into have no scene scripts in any dump we have -
 * Lohen's three among them. The player can still enter, because the scene and its points exist, but
 * the room is empty: no NPC, no gadget, no trigger. The "enter the dungeon" step completes on
 * arrival and then the quest dead-ends, because the next step waits on a Lua notify or a cutscene
 * report that only the missing scripts could ever produce.
 *
 * <p>So for those scenes only, the steps that nothing in the world can satisfy are pushed the same
 * way {@code quest_advance} pushes them: the step's own finish condition is fired back at it with
 * its own parameters, which runs its finishExec and carries the chain on. It stops at the first step
 * the player can actually do something about - a talk, a kill, leaving the scene - so it advances
 * past the gap rather than skipping the quest.
 */
public final class ScriptlessQuestDungeon {
    /** Long enough for the client to finish loading the scene and report the quest step. */
    private static final int DELAY_MS = 6000;

    /** How many steps in a row may be pushed, so a data oddity cannot walk a whole questline. */
    private static final int MAX_STEPS = 6;

    private ScriptlessQuestDungeon() {}

    public static void install(Scene scene, DungeonData dungeonData) {
        if (scene == null || dungeonData == null) return;
        if (!Configuration.GAME_OPTIONS.advanceQuestsInScriptlessDungeons) return;

        // A scene with scripts drives its own quest events; leave it alone.
        if (scene.getScriptManager().isInit()) return;

        var delayTicks =
                Math.max(1, DELAY_MS / Math.max(1, Configuration.GAME_INFO.tickRateMs));
        Grasscutter.getGameServer()
                .getScheduler()
                .scheduleDelayedTask(() -> advance(scene, dungeonData), delayTicks);
    }

    private static void advance(Scene scene, DungeonData dungeonData) {
        var players = scene.getPlayers();
        if (players.isEmpty()) return;

        for (var player : new ArrayList<>(players)) {
            if (player.getScene() != scene) continue;

            for (var quest : questsWaitingOn(player, dungeonData.getId())) {
                pushThroughGap(player, quest, dungeonData);
            }
        }
    }

    /** Active main quests with a step that names this dungeon. */
    private static List<GameMainQuest> questsWaitingOn(Player player, int dungeonId) {
        var out = new ArrayList<GameMainQuest>();
        for (var quest : player.getQuestManager().getMainQuests().values()) {
            if (quest.isFinished()) continue;

            var names =
                    quest.getChildQuests().values().stream()
                            .map(GameQuest::getQuestData)
                            .filter(java.util.Objects::nonNull)
                            .anyMatch(
                                    data ->
                                            data.getFinishCond().stream()
                                                    .anyMatch(
                                                            cond ->
                                                                    isDungeonCond(cond.getType())
                                                                            && cond.getParam() != null
                                                                            && cond.getParam().length > 0
                                                                            && cond.getParam()[0] == dungeonId));
            if (names) out.add(quest);
        }
        return out;
    }

    private static boolean isDungeonCond(QuestContent type) {
        return type == QuestContent.QUEST_CONTENT_ENTER_DUNGEON
                || type == QuestContent.QUEST_CONTENT_FINISH_DUNGEON;
    }

    /**
     * Pushes the quest's current step while it is one only the missing scripts could finish, and
     * stops as soon as the player has something to do.
     */
    private static void pushThroughGap(Player player, GameMainQuest quest, DungeonData dungeonData) {
        var questManager = player.getQuestManager();

        for (int pushed = 0; pushed < MAX_STEPS; pushed++) {
            var step =
                    quest.getChildQuests().values().stream()
                            .filter(q -> q.getState() == QuestState.QUEST_STATE_UNFINISHED)
                            .filter(q -> q.getQuestData() != null)
                            .min(Comparator.comparingInt(q -> q.getQuestData().getOrder()))
                            .orElse(null);
            if (step == null) return;

            var conds = step.getQuestData().getFinishCond();
            if (conds == null || conds.isEmpty()) return;

            var blocked =
                    conds.stream()
                            .allMatch(
                                    cond ->
                                            isDungeonCond(cond.getType())
                                                    || cond.getType() == QuestContent.QUEST_CONTENT_LUA_NOTIFY
                                                    || (cond.getType() == QuestContent.QUEST_CONTENT_FINISH_PLOT
                                                            && cond.getParam() != null
                                                            && cond.getParam().length > 0
                                                            && cond.getParam()[0] == step.getSubQuestId()));
            if (!blocked) return; // a talk, a kill, leaving the scene - the player's move now

            for (var cond : conds) {
                if (cond.getType() == null) continue;
                questManager.triggerEvent(
                        cond.getType(),
                        cond.getParamStr() == null ? "" : cond.getParamStr(),
                        cond.getParam() == null ? new int[0] : cond.getParam());
            }

            Grasscutter.getLogger()
                    .info(
                            "[ScriptlessDungeon] Pushed step {} of quest {} in scene {} (dungeon {}), which only the"
                                    + " missing scripts could have finished.",
                            step.getSubQuestId(),
                            quest.getParentQuestId(),
                            player.getSceneId(),
                            dungeonData.getId());

            if (step.getState() == QuestState.QUEST_STATE_UNFINISHED) return; // it did not take; stop
        }
    }
}
