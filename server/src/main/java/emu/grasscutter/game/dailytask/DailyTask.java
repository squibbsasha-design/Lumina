package emu.grasscutter.game.dailytask;

import dev.morphia.annotations.Entity;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.Getter;

@Getter
@Entity
public class DailyTask {
    private int rewardId;
    private int taskId;
    private int finishProgress;
    private int progress;
    private boolean finished;

    /**
     * Which monsters of this commission have already been killed, as (group, config) pairs.
     *
     * <p>A commission is a one-off: the monsters it spawns must not count twice, and unloading and
     * reloading its group must not put a killed one back. Without this, walking away from a
     * commission and returning respawned its monsters and let the same kill count again.
     */
    private Set<Long> defeatedMonsterKeys = new HashSet<>();

    public DailyTask() {}

    private DailyTask(
            int rewardId,
            int taskId,
            int finishProgress,
            int progress,
            boolean finished) {
        this.rewardId = rewardId;
        this.taskId = taskId;
        this.finishProgress = finishProgress;
        this.progress = progress;
        this.finished = finished;
    }

    @Nullable
    public static DailyTask create(Player owner, int dailyTaskId) {
        var data = GameData.getDailyTaskDataMap().get(dailyTaskId);

        if (data == null || owner.getDailyTaskManager() == null) {
            return null;
        }

        int rewardId =
                owner.getDailyTaskManager()
                        .getRewardId(data.getTaskRewardId());

        return new DailyTask(
                rewardId,
                dailyTaskId,
                data.getFinishProgress(),
                0,
                false);
    }

    public boolean addProgress(int amount) {
        if (this.finished || amount <= 0) {
            return false;
        }

        int oldProgress = this.progress;

        this.progress =
                Math.min(
                        this.finishProgress,
                        this.progress + amount);

        if (this.progress >= this.finishProgress) {
            this.finished = true;
        }

        return this.progress != oldProgress;
    }

    public boolean finish() {
        if (this.finished) {
            return false;
        }

        this.progress = this.finishProgress;
        this.finished = true;
        return true;
    }

    /** This tree has no generated class for the message, so it is written by hand. */
    public byte[] toProto() {
        return DailyTaskProto.info(this);
    }

    /** Named as the message names it, for {@link DailyTaskProto}. */
    /** Group and config together identify one spawned monster. */
    private static long createMonsterKey(int groupId, int configId) {
        return ((long) groupId << 32) | (configId & 0xffffffffL);
    }

    /** Documents written before this field existed come back with null here. */
    private Set<Long> getOrCreateDefeatedMonsterKeys() {
        if (this.defeatedMonsterKeys == null) {
            this.defeatedMonsterKeys = new HashSet<>();
        }

        return this.defeatedMonsterKeys;
    }

    /** Records a kill, and says whether it is the first time this monster has been counted. */
    public boolean markMonsterDefeated(int groupId, int configId) {
        if (groupId <= 0 || configId <= 0) return false;

        return this.getOrCreateDefeatedMonsterKeys().add(createMonsterKey(groupId, configId));
    }

    public boolean isMonsterDefeated(int groupId, int configId) {
        if (groupId <= 0 || configId <= 0) return false;

        return this.getOrCreateDefeatedMonsterKeys().contains(createMonsterKey(groupId, configId));
    }

    public int getDailyTaskId() {
        return this.taskId;
    }
}