package emu.grasscutter.server.packet.send;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.InvestigationTargetData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.InvestigationOuterClass.Investigation;
import emu.grasscutter.net.proto.InvestigationTargetOuterClass.InvestigationTarget;
import emu.grasscutter.net.proto.PlayerInvestigationAllInfoNotifyOuterClass.PlayerInvestigationAllInfoNotify;
import java.util.stream.Collectors;

/**
 * The Adventurer Handbook's chapters and the tasks inside them.
 *
 * <p>Without this the handbook has no chapters to show and reports its pages as locked, which is
 * how a server that never sent it looked from the inside. The chapters and their tasks come
 * straight out of the resource set; how far along each task is does not, because the ids the tasks
 * are counted by belong to the client's own numbering and match nothing in the quest tables. So the
 * pages open and read correctly, and the counters sit at zero.
 */
public class PacketPlayerInvestigationAllInfoNotify extends BasePacket {

    /**
     * What to put in field 9 of the task message - the one field of the whole system that could not
     * be recovered from the dump, because it appears in only two messages across all 9625 of them
     * and so had nothing to be cross-matched against.
     */
    public enum UnknownField {
        /** Leave it out. Unlocks the pages; leaves the task rows blank. */
        NONE,
        /** The task's own id, 60001 and up. */
        TARGET_ID,
        /** The chapter the task belongs to. */
        INVESTIGATION_ID,
        /** The order the handbook lists the task in. */
        SORT_ORDER,
        /** The reward handed out for the task. */
        REWARD_ID,
        /**
         * The task's quest id, the value field 5 has carried all along.
         *
         * <p>Field 9 is inert when given a task id and hangs the client outright when given a
         * chapter id - 10001 to 50001, which is squarely inside the range of real quest ids. A
         * field that is harmless for one range of numbers and fatal for another is being looked up,
         * not counted, and quest ids are what it would be looked up in. That points at field 9
         * carrying the quest id and field 5 carrying something else - the reverse of what was
         * deduced, and the one arrangement never tried.
         */
        QUEST_ID,
        /** Whatever number was asked for, for narrowing down what the field means. */
        LITERAL
    }

    /** Keep the direct field-5 task list confirmed by the local 7.0 protocol dump. */
    public PacketPlayerInvestigationAllInfoNotify(
            java.util.List<Investigation> investigations,
            emu.grasscutter.net.proto.PlayerInvestigationTargetNotifyOuterClass.PlayerInvestigationTargetNotify targets) {
        super(PacketOpcodes.PlayerInvestigationAllInfoNotify);
        var proto = PlayerInvestigationAllInfoNotify.newBuilder().addAllInvestigationList(investigations);
        if (targets != null) {
            proto.addAllInvestigationTargetList(targets.getInvestigationTargetListList());
        }
        this.setData(proto.build());
    }

    public PacketPlayerInvestigationAllInfoNotify(Player player) {
        this(player, UnknownField.NONE);
    }

    /**
     * What goes in the field that names a task.
     *
     * <p>Field 5 resolved to `quest_id` off twelve agreeing messages, and the resource set gives
     * every Experience task one - 6000001 and up. But the task also has an id of its own, 60001 and
     * up, and the client draws the rows it recognises: if it looks tasks up by that id instead,
     * every row sent so far has named something it has never heard of, which is a page of nothing.
     * This is the one field never varied while the rows stayed blank.
     */
    public enum IdentityMode {
        QUEST_ID,
        TARGET_ID,
        /**
         * The chapter the task belongs to.
         *
         * <p>The 3.4 definition of this message names its five fields - quest_id, state, progress,
         * total_progress and investigation_id - and field numbers are the only thing that changes
         * between versions. So 7.0's four uint32s at 5, 7, 9 and 13 are those four values in some
         * order, and the pairing never tried is investigation_id at 5 with quest_id at 9. It also
         * explains the freeze: a chapter id put into field 9 while field 9 is really the quest slot
         * sends the client looking for quest 10001.
         */
        INVESTIGATION_ID
    }

    /**
     * What state a task is reported in.
     *
     * <p>Only IN_PROGRESS and COMPLETE have been tried. INVALID - which on the wire means the field
     * is simply absent - has not, and it is what an untouched task would carry if the client treats
     * "in progress" as something a task only becomes once started.
     */
    public enum EntryState {
        INVALID,
        IN_PROGRESS,
        COMPLETE
    }

    /** How a chapter reports the size of the job. */
    public enum TotalMode {
        /** Every task's goal added up. */
        SUM,
        /** How many tasks there are. */
        COUNT
    }

    /** The task rows built for the last message, so they can be resent on their own. */
    @lombok.Getter private java.util.List<InvestigationTarget> builtTargets = new java.util.ArrayList<>();

    /** The chapters built for the last message, for the same reason. */
    @lombok.Getter private java.util.List<Investigation> builtInvestigations = new java.util.ArrayList<>();

    public PacketPlayerInvestigationAllInfoNotify(Player player, UnknownField unknownField) {
        // COUNT, not SUM: a chapter reports how many tasks it holds. Chapter 1 read "0/20" with
        // the goals added up and "0/4" with them counted, and four is what it actually has.
        this(player, unknownField, TotalMode.COUNT, false);
    }

    public PacketPlayerInvestigationAllInfoNotify(
            Player player, UnknownField unknownField, TotalMode totalMode, boolean markComplete) {
        this(player, unknownField, totalMode, markComplete, 0);
    }

    public PacketPlayerInvestigationAllInfoNotify(
            Player player,
            UnknownField unknownField,
            TotalMode totalMode,
            boolean markComplete,
            int literal) {
        this(player, unknownField, totalMode, markComplete, literal, IdentityMode.QUEST_ID);
    }



    public PacketPlayerInvestigationAllInfoNotify(
            Player player,
            UnknownField unknownField,
            TotalMode totalMode,
            boolean markComplete,
            int literal,
            IdentityMode identityMode) {
        this(player, unknownField, totalMode, markComplete, literal, identityMode, java.util.Set.of());
    }

    /** Only the chapters named, or every chapter when the set is empty. */
    public PacketPlayerInvestigationAllInfoNotify(
            Player player,
            UnknownField unknownField,
            TotalMode totalMode,
            boolean markComplete,
            int literal,
            IdentityMode identityMode,
            java.util.Set<Integer> onlyChapters) {
        this(player, unknownField, totalMode, markComplete, literal, identityMode, onlyChapters,
                markComplete ? EntryState.COMPLETE : EntryState.IN_PROGRESS);
    }

    public PacketPlayerInvestigationAllInfoNotify(
            Player player,
            UnknownField unknownField,
            TotalMode totalMode,
            boolean markComplete,
            int literal,
            IdentityMode identityMode,
            java.util.Set<Integer> onlyChapters,
            EntryState entryState) {
        this(player, unknownField, totalMode, markComplete, literal, identityMode, onlyChapters,
                entryState, false);
    }

    /**
     * @param swapProgress put the requirement in field 7 and the amount done in 13, rather than the
     *     other way round. Field 7 has carried the amount done - always zero, so always omitted -
     *     which would mean every task has gone out with a requirement of nothing if these two are
     *     the wrong way round. A task that needs nothing is a task with no reason to be drawn.
     */
    public PacketPlayerInvestigationAllInfoNotify(
            Player player,
            UnknownField unknownField,
            TotalMode totalMode,
            boolean markComplete,
            int literal,
            IdentityMode identityMode,
            java.util.Set<Integer> onlyChapters,
            EntryState entryState,
            boolean swapProgress) {
        super(PacketOpcodes.PlayerInvestigationAllInfoNotify);

        var proto = PlayerInvestigationAllInfoNotify.newBuilder();

        var targetsByInvestigation =
                GameData.getInvestigationTargetDataMap().values().stream()
                        .filter(target -> !target.isDisuse())
                        .collect(Collectors.groupingBy(InvestigationTargetData::getInvestigationId));

        for (var investigation : GameData.getInvestigationDataMap().values()) {
            // A whole-set send carries chapters this account cannot reach - ranks it has not
            // earned, and the Serenitea Pot and card game, whose systems this server does not run
            // at all. If the client checks the batch and throws it out on the first entry it
            // cannot place, one unreachable chapter costs every row on the page.
            if (!onlyChapters.isEmpty() && !onlyChapters.contains(investigation.getId())) continue;
            var targets = targetsByInvestigation.get(investigation.getId());
            if (targets == null) {
                Grasscutter.getLogger().info("HANDBOOK missing config id={}", investigation.getId());
                continue;
            }

            var total = 0;
            for (var target : targets) {
                total += target.getProgress();

                var targetProto =
                        InvestigationTarget.newBuilder()
                                .setQuestId(
                                        switch (identityMode) {
                                            case TARGET_ID -> target.getId();
                                            case INVESTIGATION_ID -> target.getInvestigationId();
                                            case QUEST_ID -> target.getQuestId();
                                        })
                                // investigation_id is deliberately not set. Field 9 of this message
                                // is the one field of the five that could not be recovered from the
                                // dump - it appears in only two messages in the whole set, so there
                                // was nothing to cross-match it against, and the name on it here is
                                // a guess. Sending a guess is what stalled the client's loading
                                // screen the first time. Left unset it costs nothing on the wire.
                                .setProgress(swapProgress ? target.getProgress() : 0)
                                .setTotalProgress(swapProgress ? 0 : target.getProgress())
                                .setState(
                                        switch (entryState) {
                                            case COMPLETE -> InvestigationTarget.InvestigationTargetState
                                                    .INVESTIGATION_TARGET_STATE_COMPLETE;
                                            case IN_PROGRESS -> InvestigationTarget.InvestigationTargetState
                                                    .INVESTIGATION_TARGET_STATE_IN_PROGRESS;
                                            case INVALID -> InvestigationTarget.InvestigationTargetState
                                                    .INVESTIGATION_TARGET_STATE_INVALID;
                                        });
                if (markComplete && !swapProgress) targetProto.setProgress(target.getProgress());

                switch (unknownField) {
                    case TARGET_ID -> targetProto.setInvestigationId(target.getId());
                    case INVESTIGATION_ID -> targetProto.setInvestigationId(target.getInvestigationId());
                    case SORT_ORDER -> targetProto.setInvestigationId(target.getSortOrder());
                    case REWARD_ID -> targetProto.setInvestigationId(target.getRewardId());
                    case QUEST_ID -> targetProto.setInvestigationId(target.getQuestId());
                    case LITERAL -> targetProto.setInvestigationId(literal);
                    case NONE -> {}
                }

                var built = targetProto.build();
                // Chapter 1 only. Every entry at info level is 240 lines on each world entry, which
                // buries the log the moment this stops being the thing under investigation; the
                // counts below still cover the whole message.
                if (target.getInvestigationId() == 10001)
                    Grasscutter.getLogger()
                        .info(
                                "HANDBOOK_ENTRY id={} progress={} required={} state={} reward={} chapter={}",
                                built.getQuestId(),
                                built.getProgress(),
                                built.getTotalProgress(),
                                built.getState(),
                                target.getRewardId(),
                                target.getInvestigationId());
                this.builtTargets.add(built);
                proto.addInvestigationTargetList(built);
            }

            var reported = totalMode == TotalMode.COUNT ? targets.size() : total;
            Grasscutter.getLogger()
                    .info(
                            "HANDBOOK chapter={} investigations_loaded={} total={} state={}",
                            investigation.getId(),
                            targets.size(),
                            reported,
                            markComplete ? "COMPLETE" : "IN_PROGRESS");
            var chapterProto =
                    Investigation.newBuilder()
                            .setId(investigation.getId())
                            .setProgress(markComplete ? reported : 0)
                            .setTotalProgress(reported)
                            .setState(
                                    markComplete
                                            ? Investigation.InvestigationState.INVESTIGATION_STATE_COMPLETE
                                            : Investigation.InvestigationState.INVESTIGATION_STATE_IN_PROGRESS)
                            .build();
            this.builtInvestigations.add(chapterProto);
            proto.addInvestigationList(chapterProto);
        }

        var message = proto.build();

        // What the resources hold, what was built out of them, and what survived into the message -
        // three numbers that have to agree. If the last is zero the builder is at fault; if it is
        // not zero and the page is still blank, the shape is.
        Grasscutter.getLogger()
                .info(
                        "HANDBOOK entry_config_count={} entry_state_count={} protobuf_entry_count={} chapters={}",
                        GameData.getInvestigationTargetDataMap().size(),
                        this.builtTargets.size(),
                        message.getInvestigationTargetListCount(),
                        message.getInvestigationListCount());

        // Serialise and read it straight back, so the count is the wire's rather than the builder's.
        try {
            var bytes = message.toByteArray();
            var reparsed =
                    PlayerInvestigationAllInfoNotify.parseFrom(bytes);
            Grasscutter.getLogger()
                    .info(
                            "HANDBOOK wire_bytes={} reparsed_entries={} reparsed_chapters={}",
                            bytes.length,
                            reparsed.getInvestigationTargetListCount(),
                            reparsed.getInvestigationListCount());
        } catch (Exception e) {
            Grasscutter.getLogger().error("HANDBOOK could not re-read its own message", e);
        }

        this.setData(message);
    }
}
