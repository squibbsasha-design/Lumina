package emu.grasscutter.game.quest;

import static emu.grasscutter.GameConstants.DEBUG;
import static emu.grasscutter.config.Configuration.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.net.proto.ChapterStateOuterClass.ChapterState;
import emu.grasscutter.data.binout.*;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.GivingRecordOuterClass.GivingRecord;
import emu.grasscutter.server.packet.send.*;
import io.netty.util.concurrent.FastThreadLocalThread;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.annotation.Nonnull;
import lombok.*;

public final class QuestManager extends BasePlayerManager {
    @Getter private final Player player;

    @Getter private final Int2ObjectMap<GameMainQuest> mainQuests;
    @Getter private Int2ObjectMap<int[]> acceptProgressLists;
    @Getter private final List<Integer> loggedQuests;

    private long lastHourCheck = 0;
    private long lastDayCheck = 0;

    /**
     * True while onLogin is replaying the player's quests back into the world.
     *
     * <p>Restoring a save re-runs each active quest's setup, and quests genuinely start during it -
     * the level thresholds are re-fired, and rewind() re-runs the step a quest is sitting on. Every
     * one of those calls GameQuest.start(), which announces a chapter to the client, and the client
     * draws a banner for each. So a player who had done nothing since yesterday still watched the
     * same chapters announce themselves on every single login.
     *
     * <p>The quests still start and the client is still told about them through
     * QuestListUpdateNotify; only the chapter banner is held back, because a chapter that was begun
     * weeks ago is not news. A chapter begun during play announces itself normally.
     *
     * <p>volatile because quest events run on {@link #eventExecutor}, a different thread from the
     * one handling login; without it that thread could go on reading a stale false.
     */
    @Getter private transient volatile boolean restoringOnLogin = false;

    // One thread, not four: quest events mutate shared quest state and racing them corrupted it.
    public static final ExecutorService eventExecutor =
            new ThreadPoolExecutor(
                    1,
                    1,
                    60,
                    TimeUnit.SECONDS,
                    new LinkedBlockingDeque<>(1000),
                    FastThreadLocalThread::new,
                    new ThreadPoolExecutor.CallerRunsPolicy());

    public static long getQuestKey(int mainQuestId) {
        QuestEncryptionKey questEncryptionKey = GameData.getMainQuestEncryptionMap().get(mainQuestId);
        return questEncryptionKey != null ? questEncryptionKey.getEncryptionKey() : 0L;
    }

    public QuestManager(Player player) {
        super(player);

        this.player = player;
        this.mainQuests = new Int2ObjectOpenHashMap<>();
        this.loggedQuests = new ArrayList<>();
        // Synchronized: enableQuests() drives thousands of triggerEvent calls on the login thread
        // while queued events (the game-time tick among them) drive their own on another. Both do
        // putIfAbsent here, and a fastutil map torn by two writers rehashes into a negative index -
        // "Index -1 out of bounds" - which killed PlayerLoginReq halfway and left the client sitting
        // on a white loading screen with the scene notify never sent.
        this.acceptProgressLists = Int2ObjectMaps.synchronize(new Int2ObjectOpenHashMap<>());

        if (DEBUG) {
            this.loggedQuests.addAll(
                    List.of(
                            31101, // Quest which holds talks 30902 and 30904.
                            35001, // Quest which unlocks world border and starts act 2.
                            30901, // Quest which is completed upon finishing all 3 initial dungeons.
                            30903, // Quest which is finished when re-entering scene 3. (home world)
                            30904, // Quest which unlocks the Adventurers' Guild
                            46904, // Quest which is required to be started, but not completed for 31101's talks
                            // to begin.
                            // This quest is related to obtaining your first Anemoculus.

                            35104, // Quest which is required to be finished for 46904 to begin.
                            // This quest requires 31101 not be finished.
                            // This quest should be accepted when the account is created.

                            // These quests currently have bugged triggers.
                            30700, // Quest which is responsible for unlocking Crash Course.
                            30800, // Quest which is responsible for unlocking Sparks Amongst the Pages.
                            47001,
                            47002,
                            47003,
                            47004,
                            2010103,
                            2010144, // Prologue Act 2: Chasing Shadows,
                            2012 // This is the main quest ID for Chapter 2 Act 1.
                            // Used for debugging giving items.
                            ));
        }
    }

    /** Checks if questing can be enabled. */
    public boolean isQuestingEnabled() {
        // Check if scripts are enabled.
        if (!SERVER.game.enableScriptInBigWorld) {
            Grasscutter.getLogger().warn("Questing is disabled without scripts enabled.");
            return false;
        }

        return GAME_OPTIONS.questing.enabled;
    }

    /**
     * Attempts to add the giving action.
     *
     * @param givingId The giving action ID.
     */
    public void addGiveItemAction(int givingId) throws IllegalStateException {
        var progress = this.player.getPlayerProgress();
        var givings = progress.getItemGivings();

        // Check if the action is not present.
        if (!givings.containsKey(givingId)) {
            givings.put(givingId, ItemGiveRecord.resolve(givingId));
            player.save();
        }

        this.sendGivingRecords();
    }

    /**
     * Marks a giving action as completed.
     *
     * @param givingId The giving action ID.
     */
    public void markCompleted(int givingId) {
        var progress = this.player.getPlayerProgress();
        var givings = progress.getItemGivings();

        // Check if the action is already present.
        if (!givings.containsKey(givingId)) {
            throw new IllegalStateException("Giving action " + givingId + " is not active.");
        }

        // Mark the action as finished.
        givings.get(givingId).setFinished(true);
        // Save the givings.
        player.save();

        this.sendGivingRecords();
    }

    /**
     * Attempts to remove the giving action.
     *
     * @param givingId The giving action ID.
     */
    public void removeGivingItemAction(int givingId) {
        var progress = this.player.getPlayerProgress();
        var givings = progress.getItemGivings();

        // Check if the action is already present.
        if (!givings.containsKey(givingId)) {
            throw new IllegalStateException("Giving action " + givingId + " is not active.");
        }

        // Remove the action.
        givings.remove(givingId);
        // Save the givings.
        player.save();

        this.sendGivingRecords();
    }

    /**
     * @return Serialized giving records to be used in a packet.
     */
    public Collection<GivingRecord> getGivingRecords() {
        return this.getPlayer().getPlayerProgress().getItemGivings().values().stream()
                .map(ItemGiveRecord::toProto)
                .toList();
    }

    /**
     * Attempts to start the bargain.
     *
     * @param bargainId The bargain ID.
     */
    public void startBargain(int bargainId) {
        var progress = this.player.getPlayerProgress();
        var bargains = progress.getBargains();

        // Check if the bargain is already present.
        if (bargains.containsKey(bargainId)) {
            throw new IllegalStateException("Bargain " + bargainId + " is already active.");
        }

        // Add the action.
        var bargain = BargainRecord.resolve(bargainId);
        bargains.put(bargainId, bargain);
        // Save the bargains.
        this.player.save();

        // Send the player the start packet.
        this.player.sendPacket(new PacketBargainStartNotify(bargain));
    }

    /**
     * Attempts to stop the bargain.
     *
     * @param bargainId The bargain ID.
     */
    public void stopBargain(int bargainId) {
        var progress = this.player.getPlayerProgress();
        var bargains = progress.getBargains();

        // Check if the bargain is already present.
        if (!bargains.containsKey(bargainId)) {
            throw new IllegalStateException("Bargain " + bargainId + " is not active.");
        }

        // Remove the action.
        bargains.remove(bargainId);
        // Save the bargains.
        this.player.save();

        // Send the player the stop packet.
        this.player.sendPacket(new PacketBargainTerminateNotify(bargainId));
    }

    /** Sends the giving records to the player. */
    public void sendGivingRecords() {
        // Send the record to the player.
        this.player.sendPacket(new PacketGivingRecordNotify(this.getGivingRecords()));
    }

    public void onLogin() {
        // Everything below replays an existing save rather than reacting to something the player
        // did, so chapter banners are held back for its duration. See restoringOnLogin.
        this.restoringOnLogin = true;
        try {
            this.restoreOnLogin();
        } finally {
            this.restoringOnLogin = false;
        }
    }

    private void restoreOnLogin() {
        if (this.isQuestingEnabled()) {
            this.enableQuests();
            this.sendGivingRecords();
        }

        List<GameMainQuest> activeQuests = getActiveMainQuests();
        for (GameMainQuest quest : activeQuests) {
            // rewind() is still called for its side effects: it re-runs the active step's setup so
            // the world matches the quest again after a fresh login. The position it hands back is
            // deliberately ignored. Applying it moved the player to that quest's rewind point, and
            // this loop runs over EVERY active main quest - roughly a hundred of them - so the last
            // one to return a position won, and logging in dropped the player at some unrelated
            // quest's starting point instead of where they logged out.
            quest.rewind();
            // Re-register region triggers for whatever step each quest is sitting on. The scene is
            // built fresh at login, so without this a step waiting on ENTER_REGION was left waiting
            // on a region that no longer exists in the world - the objective could never complete,
            // and the quest looked stuck for good.
            for (GameQuest sub : quest.getChildQuests().values()) {
                if (sub.getState() == QuestState.QUEST_STATE_UNFINISHED) {
                    try {
                        sub.loadTriggers();
                    } catch (Exception e) {
                        Grasscutter.getLogger()
                                .warn(
                                        "Could not restore triggers for quest {}: {}",
                                        sub.getSubQuestId(),
                                        e.getMessage());
                    }
                }
            }

            quest.checkProgress();
        }

        if (this.player.getActivityManager() != null)
            this.player.getActivityManager().triggerActivityConditions();

        // Off by default: announcing every begun and finished chapter makes the client show a banner
        // for each one on the way in. It is also what fills the chapter headers and act progress in
        // the Quests menu, so it is a config switch rather than a dead method.
        if (emu.grasscutter.config.Configuration.GAME_OPTIONS.sendChapterStatesOnLogin) {
            this.sendChapterStates();
        }
    }

    /**
     * Tells the client which story chapters have been begun and finished.
     *
     * <p>A chapter is announced once, at the moment the quest that opens or closes it changes state,
     * and nothing said it again afterwards. Log out and the client came back knowing nothing about
     * any chapter, so everything keyed off chapter progress - the Adventurer Handbook's chapter
     * pages among them - read as locked, with no way to earn the unlock a second time. The state is
     * derivable from the quests themselves, so state it again on every login.
     */
    @SuppressWarnings("unused")
    private void sendChapterStates() {
        for (var chapter : GameData.getChapterDataMap().values()) {
            var end = this.getQuestById(chapter.getEndQuestId());
            if (end != null && end.getState() == QuestState.QUEST_STATE_FINISHED) {
                this.getPlayer()
                        .sendPacket(new PacketChapterStateNotify(chapter.getId(), ChapterState.CHAPTER_STATE_END));
                continue;
            }

            var begin = this.getQuestById(chapter.getBeginQuestId());
            if (begin != null && begin.getState() != QuestState.QUEST_STATE_UNSTARTED) {
                this.getPlayer()
                        .sendPacket(
                                new PacketChapterStateNotify(chapter.getId(), ChapterState.CHAPTER_STATE_BEGIN));
            }
        }
    }

    public void onTick() {
        var world = this.getPlayer().getWorld();
        if (world == null) return;

        this.checkTimeVars();
        // trigger game time tick for quests
        this.queueEvent(QuestContent.QUEST_CONTENT_GAME_TIME_TICK);
    }

    private void checkTimeVars() {
        val currentDays = player.getWorld().getTotalGameTimeDays();
        val currentHours = player.getWorld().getTotalGameTimeHours();
        boolean checkDays = currentDays != lastDayCheck;
        boolean checkHours = currentHours != lastHourCheck;

        if (!checkDays && !checkHours) {
            return;
        }

        this.lastDayCheck = currentDays;
        this.lastHourCheck = currentHours;

        player
                .getActiveQuestTimers()
                .forEach(
                        mainQuestId -> {
                            if (checkHours) {
                                this.queueEvent(QuestCond.QUEST_COND_TIME_VAR_GT_EQ, mainQuestId);
                                this.queueEvent(QuestContent.QUEST_CONTENT_TIME_VAR_GT_EQ, mainQuestId);
                            }
                            if (checkDays) {
                                this.queueEvent(QuestCond.QUEST_COND_TIME_VAR_PASS_DAY, mainQuestId);
                                this.queueEvent(QuestContent.QUEST_CONTENT_TIME_VAR_PASS_DAY, mainQuestId);
                            }
                        });
    }

    private List<GameMainQuest> addMultMainQuests(Set<Integer> mainQuestIds) {
        List<GameMainQuest> newQuests = new ArrayList<>();
        for (Integer id : mainQuestIds) {
            getMainQuests().put(id.intValue(), new GameMainQuest(this.player, id));
            getMainQuestById(id).save();
            newQuests.add(getMainQuestById(id));
        }
        return newQuests;
    }

    public void enableQuests() {
        GameData.getBeginCondQuestMap()
                .keySet()
                .forEach(
                        x -> {
                            if (x.contains("QUEST_COND_STATE_NOT_EQUAL"))
                                this.triggerEvent(
                                        QuestCond.QUEST_COND_STATE_NOT_EQUAL, null, Integer.parseInt(x.substring(26)));
                            if (x.contains("QUEST_COND_STATE_EQUAL"))
                                this.triggerEvent(
                                        QuestCond.QUEST_COND_STATE_EQUAL, null, Integer.parseInt(x.substring(22)));
                        });
        this.triggerEvent(QuestCond.QUEST_COND_NONE, null, 0);

        // Quests are looked up by the exact value on the condition, so firing this once with 1 only
        // ever fetched quests that ask for level 1. A quest wanting level 12 was never retrieved, its
        // slot in acceptProgressLists stayed 0, and an "at least level N and quest X finished" pair
        // could never complete - the quest simply never appeared, however high the player's level.
        // Fire every threshold the player has actually reached. The condition itself re-checks the
        // real level, so announcing a threshold the player meets is exactly what it expects.
        for (int level = 1; level <= this.player.getLevel(); level++) {
            this.triggerEvent(QuestCond.QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER, null, level);
        }
    }

    /**
     * Returns the default value of a global variable.
     *
     * @param variable The variable ID.
     * @return The default value.
     */
    public int getGlobalVarDefault(int variable) {
        var questGlobalVarData = GameData.getQuestGlobalVarDataMap().get(variable);
        return questGlobalVarData != null ? questGlobalVarData.getDefaultValue() : 0;
    }

    /*
     * Looking through mainQuests 72201-72208 and 72174, we can infer that a questGlobalVar's default value is 0
     */
    public Integer getQuestGlobalVarValue(Integer variable) {
        return getPlayer()
                .getQuestGlobalVariables()
                .computeIfAbsent(variable, k -> this.getGlobalVarDefault(variable));
    }

    public void setQuestGlobalVarValue(int variable, int setVal) {
        var prevVal = this.getPlayer().getQuestGlobalVariables().put(variable, setVal);
        if (prevVal == null) {
            prevVal = this.getGlobalVarDefault(variable);
        }
        var newVal = this.getQuestGlobalVarValue(variable);

        Grasscutter.getLogger()
                .debug("Changed questGlobalVar {} value from {} to {}", variable, prevVal, newVal);
        this.triggerQuestGlobalVarAction(variable, setVal);
    }

    public void incQuestGlobalVarValue(int variable, int inc) {
        var prevVal = getQuestGlobalVarValue(variable);
        var newVal = getPlayer().getQuestGlobalVariables().compute(variable, (k, v) -> prevVal + inc);

        Grasscutter.getLogger()
                .debug("Incremented questGlobalVar {} value from {} to {}", variable, prevVal, newVal);
        this.triggerQuestGlobalVarAction(variable, newVal);
    }

    // In MainQuest 998, dec is passed as a positive integer
    public void decQuestGlobalVarValue(int variable, int dec) {
        var prevVal = getQuestGlobalVarValue(variable);
        this.getPlayer().getQuestGlobalVariables().put(variable, prevVal - dec);
        var newVal = getQuestGlobalVarValue(variable);

        Grasscutter.getLogger()
                .debug("Decremented questGlobalVar {} value from {} to {}", variable, prevVal, newVal);
        this.triggerQuestGlobalVarAction(variable, newVal);
    }

    public void triggerQuestGlobalVarAction(int variable, int value) {
        this.queueEvent(QuestCond.QUEST_COND_QUEST_GLOBAL_VAR_EQUAL, variable, value);
        this.queueEvent(QuestCond.QUEST_COND_QUEST_GLOBAL_VAR_GREATER, variable, value);
        this.queueEvent(QuestCond.QUEST_COND_QUEST_GLOBAL_VAR_LESS, variable, value);
        this.getPlayer().sendPacket(new PacketQuestGlobalVarNotify(getPlayer()));
    }

    public GameMainQuest getMainQuestById(int mainQuestId) {
        return getMainQuests().get(mainQuestId);
    }

    public GameMainQuest getMainQuestByTalkId(int talkId) {
        var mainQuestId = GameData.getQuestTalkMap().getOrDefault(talkId, 0);
        return getMainQuestById(mainQuestId);
    }

    public GameQuest getQuestById(int questId) {
        var questConfig = GameData.getQuestDataMap().get(questId);
        if (questConfig == null) {
            return null;
        }

        var mainQuest = getMainQuests().get(questConfig.getMainId());
        if (mainQuest == null) {
            return null;
        }

        return mainQuest.getChildQuests().get(questId);
    }

    public void forEachQuest(Consumer<GameQuest> callback) {
        for (var mainQuest : getMainQuests().values()) {
            for (var quest : mainQuest.getChildQuests().values()) {
                callback.accept(quest);
            }
        }
    }

    public void forEachMainQuest(Consumer<GameMainQuest> callback) {
        for (var mainQuest : getMainQuests().values()) {
            callback.accept(mainQuest);
        }
    }

    // TODO
    public void forEachActiveQuest(Consumer<GameQuest> callback) {
        for (var mainQuest : getMainQuests().values()) {
            for (var quest : mainQuest.getChildQuests().values()) {
                if (quest.getState() != QuestState.QUEST_STATE_FINISHED) {
                    callback.accept(quest);
                }
            }
        }
    }

    public GameMainQuest addMainQuest(QuestData questConfig) {
        var mainQuest = new GameMainQuest(getPlayer(), questConfig.getMainId());
        this.getMainQuests().put(mainQuest.getParentQuestId(), mainQuest);
        this.getPlayer().sendPacket(new PacketFinishedParentQuestUpdateNotify(mainQuest));

        return mainQuest;
    }

    public GameQuest addQuest(int questId) {
        var questConfig = GameData.getQuestDataMap().get(questId);
        if (questConfig == null) {
            return null;
        }

        return this.addQuest(questConfig);
    }

    public GameQuest addQuest(@Nonnull QuestData questConfig) {
        // Main quest
        var mainQuest = this.getMainQuestById(questConfig.getMainId());

        // Create main quest if it doesnt exist
        if (mainQuest == null) {
            mainQuest = addMainQuest(questConfig);
        }

        // Sub quest
        var quest = mainQuest.getChildQuestById(questConfig.getSubId());
        // Forcefully start
        quest.start();
        // Check conditions.
        this.checkQuestAlreadyFulfilled(quest);

        return quest;
    }

    public void startMainQuest(int mainQuestId) {
        var mainQuestData = GameData.getMainQuestDataMap().get(mainQuestId);

        if (mainQuestData == null) {
            return;
        }

        Arrays.stream(mainQuestData.getSubQuests())
                .min(Comparator.comparingInt(MainQuestData.SubQuestData::getOrder))
                .map(MainQuestData.SubQuestData::getSubId)
                .ifPresent(this::addQuest);
        // TODO find a better way then hardcoding to detect needed required quests
        // if (mainQuestId == 355){
        //     startMainQuest(361);
        //     startMainQuest(418);
        //     startMainQuest(423);
        //     startMainQuest(20509);
        // }
    }

    public void queueEvent(QuestCond condType, int... params) {
        queueEvent(condType, "", params);
    }

    public void queueEvent(QuestContent condType, int... params) {
        queueEvent(condType, "", params);
    }

    public void queueEvent(QuestContent condType, String paramStr, int... params) {
        eventExecutor.submit(() -> triggerEvent(condType, paramStr, params));
    }

    public void queueEvent(QuestCond condType, String paramStr, int... params) {
        eventExecutor.submit(() -> triggerEvent(condType, paramStr, params));
    }

    public void triggerEvent(QuestCond condType, String paramStr, int... params) {
        Grasscutter.getLogger().trace("Trigger Event {}, {}, {}", condType, paramStr, params);
        var potentialQuests = GameData.getQuestDataByConditions(condType, params[0], paramStr);
        if (potentialQuests == null) {
            return;
        }

        var questSystem = getPlayer().getServer().getQuestSystem();
        var owner = getPlayer();

        potentialQuests.forEach(
                questData -> {
                    if (this.wasSubQuestStarted(questData)) {
                        return;
                    }
                    val acceptCond = questData.getAcceptCond();
                    acceptProgressLists.putIfAbsent(questData.getId(), new int[acceptCond.size()]);
                    for (int i = 0; i < acceptCond.size(); i++) {
                        val condition = acceptCond.get(i);
                        if (condition.getType() == condType) {
                            boolean result =
                                    questSystem.triggerCondition(owner, questData, condition, paramStr, params);
                            acceptProgressLists.get(questData.getId())[i] = result ? 1 : 0;
                        }
                    }

                    boolean shouldAccept =
                            LogicType.calculate(
                                    questData.getAcceptCondComb(), acceptProgressLists.get(questData.getId()));
                    if (this.loggedQuests.contains(questData.getId())) {
                        Grasscutter.getLogger()
                                .debug(
                                        ">>> Quest {} will be {} as a result of event trigger {} ({}, {}).",
                                        questData.getId(),
                                        shouldAccept ? "accepted" : "not accepted",
                                        condType.name(),
                                        paramStr,
                                        Arrays.stream(params)
                                                .mapToObj(String::valueOf)
                                                .collect(Collectors.joining(", ")));
                        for (var i = 0; i < acceptCond.size(); i++) {
                            var condition = acceptCond.get(i);
                            Grasscutter.getLogger()
                                    .debug(
                                            "^ Condition {} has params {} with result {}.",
                                            condition.getType().name(),
                                            Arrays.stream(condition.getParam())
                                                    .filter(value -> value > 0)
                                                    .mapToObj(String::valueOf)
                                                    .collect(Collectors.joining(", ")),
                                            acceptProgressLists.get(questData.getId())[i] == 1 ? "success" : "failure");
                        }
                    }

                    if (shouldAccept && acceptCond.isEmpty() && !isQuestOpeningStep(questData)) {
                        // A step with no accept conditions at all is filed under QUEST_COND_NONE, which
                        // enableQuests() fires at every login - so every such step in the resource set is
                        // handed out on the way in. For the step a quest opens on that is the intent. For
                        // a step in the middle of one it is wrong twice over: the player is given an
                        // objective without the lead-up that sets it up, and the quest ends up with
                        // several live steps at once, which is not something the journal can lay out.
                        return;
                    }

                    if (shouldAccept) {
                        GameQuest quest = owner.getQuestManager().addQuest(questData);
                        Grasscutter.getLogger().debug("Added quest {}", questData.getSubId());
                    }
                });
    }

    /**
     * True when no step of this quest comes before the given one, so starting it starts the quest.
     *
     * <p>Quest data taken from BinOutput carries no accept conditions - the field does not exist
     * there - so every step imported that way looks unconditional. This is what keeps the login
     * sweep from mistaking those for steps that begin a quest.
     */
    private static boolean isQuestOpeningStep(QuestData questData) {
        var main = GameData.getMainQuestDataMap().get(questData.getMainId());
        if (main == null || main.getSubQuests() == null || main.getSubQuests().length == 0) {
            return true;
        }

        var earliest = Integer.MAX_VALUE;
        for (var sub : main.getSubQuests()) {
            earliest = Math.min(earliest, sub.getOrder());
        }

        return questData.getOrder() <= earliest;
    }

    /**
     * Completes the steps a cutscene has just played for.
     *
     * <p>A step whose only finish condition is {@code QUEST_CONTENT_FINISH_PLOT} naming itself can
     * never complete on its own: the event is raised by a quest finishing and announcing its own id,
     * which is the very thing the step is waiting to do. The client's end-of-cutscene report is what
     * closes that loop, and nothing was listening for it.
     *
     * <p>Only the step the player is actually on is pushed - the lowest-order live step of its quest
     * - so a cutscene cannot walk a questline forward past what the player has seen.
     */
    public void finishWaitingPlotSteps(int cutsceneId) {
        for (var mainQuest : new ArrayList<>(this.getMainQuests().values())) {
            if (mainQuest.isFinished()) continue;

            var step =
                    mainQuest.getChildQuests().values().stream()
                            .filter(q -> q.getState() == QuestState.QUEST_STATE_UNFINISHED)
                            .filter(q -> q.getQuestData() != null)
                            .min(Comparator.comparingInt(q -> q.getQuestData().getOrder()))
                            .orElse(null);
            if (step == null) continue;

            var conds = step.getQuestData().getFinishCond();
            if (conds == null || conds.isEmpty()) continue;

            var waitingOnItsOwnPlot =
                    conds.stream()
                            .allMatch(
                                    cond ->
                                            cond.getType() == QuestContent.QUEST_CONTENT_FINISH_PLOT
                                                    && cond.getParam() != null
                                                    && cond.getParam().length > 0
                                                    && cond.getParam()[0] == step.getSubQuestId());
            if (!waitingOnItsOwnPlot) continue;

            Grasscutter.getLogger()
                    .info(
                            "[Cutscene] Cutscene {} finished; completing step {} of quest {}, which nothing else"
                                    + " could have completed.",
                            cutsceneId,
                            step.getSubQuestId(),
                            mainQuest.getParentQuestId());

            this.triggerEvent(QuestContent.QUEST_CONTENT_FINISH_PLOT, "", step.getSubQuestId(), 0);
        }
    }

    public boolean wasSubQuestStarted(QuestData questData) {
        var quest = getQuestById(questData.getId());
        if (quest == null) return false;

        return quest.state != QuestState.QUEST_STATE_UNSTARTED;
    }

    public void triggerEvent(QuestContent condType, String paramStr, int... params) {
        Grasscutter.getLogger().trace("Trigger Event {}, {}, {}", condType, paramStr, params);

        List<GameMainQuest> checkMainQuests =
                this.getMainQuests().values().stream()
                        .filter(i -> i.getState() != ParentQuestState.PARENT_QUEST_STATE_FINISHED)
                        .toList();
        for (GameMainQuest mainQuest : checkMainQuests) {
            mainQuest.tryFailSubQuests(condType, paramStr, params);
            mainQuest.tryFinishSubQuests(condType, paramStr, params);
        }
    }

    /**
     * TODO maybe trigger them delayed to allow basic communication finish first TODO move content
     * checks to use static informations where possible to allow direct already fulfilled checking
     *
     * @param quest The ID of the quest.
     */
    public void checkQuestAlreadyFulfilled(GameQuest quest) {
        Grasscutter.getThreadPool()
                .submit(
                        () -> {
                            for (var condition : quest.getQuestData().getFinishCond()) {
                                switch (condition.getType()) {
                                    case QUEST_CONTENT_OBTAIN_ITEM, QUEST_CONTENT_ITEM_LESS_THAN -> {
                                        // check if we already own enough of the item
                                        var item = getPlayer().getInventory().getItemByGuid(condition.getParam()[0]);
                                        queueEvent(
                                                condition.getType(),
                                                condition.getParam()[0],
                                                item != null ? item.getCount() : 0);
                                    }
                                    case QUEST_CONTENT_UNLOCK_TRANS_POINT -> {
                                        var scenePoints =
                                                getPlayer().getUnlockedScenePoints().get(condition.getParam()[0]);
                                        if (scenePoints != null && scenePoints.contains(condition.getParam()[1])) {
                                            queueEvent(
                                                    condition.getType(), condition.getParam()[0], condition.getParam()[1]);
                                        }
                                    }
                                    case QUEST_CONTENT_UNLOCK_AREA -> {
                                        var sceneAreas =
                                                getPlayer().getUnlockedSceneAreas().get(condition.getParam()[0]);
                                        if (sceneAreas != null && sceneAreas.contains(condition.getParam()[1])) {
                                            queueEvent(
                                                    condition.getType(), condition.getParam()[0], condition.getParam()[1]);
                                        }
                                    }
                                    case QUEST_CONTENT_PLAYER_LEVEL_UP -> queueEvent(
                                            condition.getType(), player.getLevel());
                                }
                            }
                        });
    }

    public List<QuestGroupSuite> getSceneGroupSuite(int sceneId) {
        return getMainQuests().values().stream()
                .filter(i -> i.getState() != ParentQuestState.PARENT_QUEST_STATE_FINISHED)
                .map(GameMainQuest::getQuestGroupSuites)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(i -> i.getScene() == sceneId)
                .toList();
    }

    public void loadFromDatabase() {
        List<GameMainQuest> quests = DatabaseHelper.getAllQuests(getPlayer());

        for (GameMainQuest mainQuest : quests) {
            boolean cancelAdd = false;
            mainQuest.setOwner(this.getPlayer());

            for (GameQuest quest : mainQuest.getChildQuests().values()) {
                QuestData questConfig = GameData.getQuestDataMap().get(quest.getSubQuestId());

                if (questConfig == null) {
                    mainQuest.delete();
                    cancelAdd = true;
                    break;
                }

                quest.setMainQuest(mainQuest);
                quest.setConfig(questConfig);
            }

            if (!cancelAdd) {
                this.getMainQuests().put(mainQuest.getParentQuestId(), mainQuest);
            }
        }
    }

    public List<GameMainQuest> getActiveMainQuests() {
        return getMainQuests().values().stream().filter(p -> !p.isFinished()).toList();
    }

    /**
     * Fetches dungeon IDs for quests which have a dungeon.
     *
     * @param point The associated scene point of the dungeon.
     * @return A list of dungeon IDs, or an empty list if none are found.
     */
    public List<Integer> questsForDungeon(ScenePointEntry point) {
        var pointId = point.getPointData().getId();
        // Get the active quests.
        return this.getActiveMainQuests().stream()
                // Get the sub-quests of the main quest.
                .map(GameMainQuest::getChildQuests)
                // Get the values of the sub-quests map.
                .map(Map::values)
                .map(
                        quests ->
                                quests.stream()
                                        // Get the dungeon IDs of each quest.
                                        .map(GameQuest::getDungeonIds)
                                        .map(
                                                ids ->
                                                        ids.stream()
                                                                // Find entry points which match this dungeon.
                                                                .filter(id -> id.rightInt() == pointId)
                                                                .toList())
                                        .map(
                                                ids ->
                                                        ids.stream()
                                                                // Of the remaining dungeons, find the ID of the quest dungeon.
                                                                .map(IntIntImmutablePair::leftInt)
                                                                .toList())
                                        .flatMap(Collection::stream)
                                        .toList())
                .flatMap(Collection::stream)
                .toList();
    }
}
