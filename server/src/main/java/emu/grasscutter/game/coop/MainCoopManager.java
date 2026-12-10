package emu.grasscutter.game.coop;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.CoopPointData;
import emu.grasscutter.game.player.BasePlayerManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.server.packet.send.PacketCoopPointUpdateNotify;
import emu.grasscutter.server.packet.send.PacketCoopProgressUpdateNotify;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Runs Hangout Events - what the data calls main coop.
 *
 * <p>The pieces were all here and unconnected: the menu was listed, the request to start a point was
 * answered with an acknowledgement, and nothing else. Nothing ever accepted the quest a point names,
 * nothing recorded where the player had got to, and the step condition every hangout step finishes on
 * had no handler at all - so picking a hangout put nothing in the journal and there was no way to
 * play one.
 *
 * <p>A hangout is a graph of points. Each point names the quest to accept when the player plays it
 * and the points that follow it; the player picks which branch to take from the hangout's own map,
 * and the client asks for that point by id. As the dialogue runs, the client reports the save points
 * it passes, which is what finishes the steps.
 */
public final class MainCoopManager extends BasePlayerManager {
    public MainCoopManager(Player player) {
        super(player);
    }

    private Map<Integer, MainCoopState> states() {
        var states = this.player.getMainCoopStates();
        if (states == null) {
            states = new java.util.HashMap<>();
            this.player.setMainCoopStates(states);
        }
        return states;
    }

    public MainCoopState getState(int chapterId) {
        return this.states().get(chapterId);
    }

    public MainCoopState getOrCreateState(int chapterId) {
        return this.states().computeIfAbsent(chapterId, MainCoopState::new);
    }

    /**
     * The hangout the player is genuinely in the middle of, if any.
     *
     * <p>Starting a point is not enough: the dialogue has to have reached at least one save point.
     * A point that was opened and walked away from used to count, which left the client being told
     * it was inside a hangout at every login.
     */
    public MainCoopState getRunningChapter() {
        if (!Configuration.GAME_OPTIONS.sendHangoutProgress) return null;

        for (var state : this.states().values()) {
            if (!state.isFinished() && state.getCurPointId() > 0 && !state.getSavePoints().isEmpty()) {
                return state;
            }
        }
        return null;
    }

    /**
     * Begins one point of a hangout: accepts the quest behind it, so it appears in the journal and
     * its steps start running.
     *
     * @return whether the point was found and started.
     */
    public boolean startPoint(int coopPointId) {
        var point = GameData.getCoopPointDataMap().get(coopPointId);
        if (point == null) {
            Grasscutter.getLogger().warn("[Hangout] No coop point {} in this resource set.", coopPointId);
            return false;
        }

        var state = this.getOrCreateState(point.getChapterId());
        state.setCurPointId(coopPointId);
        state.getStartedPoints().add(coopPointId);
        state.setFinished(false);

        if (point.getAcceptQuest() > 0) {
            var quest = this.player.getQuestManager().addQuest(point.getAcceptQuest());
            if (quest == null) {
                Grasscutter.getLogger()
                        .warn(
                                "[Hangout] Point {} of chapter {} names quest {}, which this resource set does not"
                                        + " have.",
                                coopPointId,
                                point.getChapterId(),
                                point.getAcceptQuest());
            } else {
                Grasscutter.getLogger()
                        .info(
                                "[Hangout] {} began point {} of chapter {}; quest {} accepted.",
                                this.player.getNickname(),
                                coopPointId,
                                point.getChapterId(),
                                point.getAcceptQuest());
            }
        }

        this.save();
        this.player.sendPacket(new PacketCoopPointUpdateNotify(this.pointProto(point, state)));
        this.player.sendPacket(new PacketCoopProgressUpdateNotify(coopPointId, true));
        return true;
    }

    /**
     * Records a save point the client has reached and pushes the quest along.
     *
     * @return every save point the player has reached in this hangout, which is what the reply owes
     *     the client.
     */
    public List<Integer> savePoint(int chapterId, int savePointId, int selfConfidence) {
        var state = this.getOrCreateState(chapterId);
        state.getSavePoints().add(savePointId);
        if (selfConfidence > 0) state.setSelfConfidence(selfConfidence);

        // This is the condition every hangout step finishes on, and the only thing that can raise it.
        this.player
                .getQuestManager()
                .queueEvent(QuestContent.QUEST_CONTENT_MAIN_COOP_ENTER_SAVE_POINT, chapterId, savePointId);

        this.advance(state);
        this.save();
        return new ArrayList<>(state.getSavePoints());
    }

    /**
     * Closes off points whose quest is done and opens what follows them.
     *
     * <p>A point is only marked finished, never started on the player's behalf: which branch to take
     * next is the player's choice, made in the hangout's own map, and the client asks for it by id.
     */
    private void advance(MainCoopState state) {
        for (var pointId : new ArrayList<>(state.getStartedPoints())) {
            if (state.getFinishedPoints().contains(pointId)) continue;

            var point = GameData.getCoopPointDataMap().get(pointId);
            if (point == null || point.getAcceptQuest() <= 0) continue;

            var quest = this.player.getQuestManager().getQuestById(point.getAcceptQuest());
            if (quest == null || quest.getState() != QuestState.QUEST_STATE_FINISHED) continue;

            state.getFinishedPoints().add(pointId);
            if ("POINT_END".equals(point.getType())) {
                state.sawEnding(pointId);
                Grasscutter.getLogger()
                        .info(
                                "[Hangout] {} reached ending {} of chapter {}.",
                                this.player.getNickname(),
                                pointId,
                                state.getChapterId());
            }

            this.player.sendPacket(new PacketCoopPointUpdateNotify(this.pointProto(point, state)));
        }
    }

    /** How one point stands for this player. */
    public emu.grasscutter.net.proto.CoopPointOuterClass.CoopPoint pointProto(
            CoopPointData point, MainCoopState state) {
        var proto =
                emu.grasscutter.net.proto.CoopPointOuterClass.CoopPoint.newBuilder()
                        .setId(point.getId())
                        .setSelfConfidence(state == null ? 0 : state.getSelfConfidence());

        if (state != null && state.getFinishedPoints().contains(point.getId())) {
            proto.setState(emu.grasscutter.net.proto.CoopPointOuterClass.CoopPoint.State.STATE_FINISHED);
        } else if (state != null
                && Configuration.GAME_OPTIONS.sendHangoutProgress
                && state.getStartedPoints().contains(point.getId())) {
            proto.setState(emu.grasscutter.net.proto.CoopPointOuterClass.CoopPoint.State.STATE_STARTED);
        } else {
            proto.setState(emu.grasscutter.net.proto.CoopPointOuterClass.CoopPoint.State.STATE_UNSTARTED);
        }

        return proto.build();
    }
}
