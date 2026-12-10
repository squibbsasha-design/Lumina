package emu.grasscutter.game.coop;

import dev.morphia.annotations.Entity;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

/** One player's progress through one Hangout Event. */
@Entity
@Getter
@Setter
public class MainCoopState {
    private int chapterId;

    /** The point the player is playing now, or the last one they played. */
    private int curPointId;

    /** Points the player has begun, in the order they began them. */
    private Set<Integer> startedPoints = new LinkedHashSet<>();

    /** Points whose quest the player has finished, so the points after them are open. */
    private Set<Integer> finishedPoints = new HashSet<>();

    /**
     * Save points the client has reported, which is how a hangout is resumed: the client replays the
     * dialogue up to the last one it is given back.
     */
    private Set<Integer> savePoints = new LinkedHashSet<>();

    private int selfConfidence;

    /** Ending point id to how many times the player has seen it. */
    private Map<Integer, Integer> seenEndings = new HashMap<>();

    /** Kept as the client sent them; their meaning is not recovered from the 7.0 dump. */
    private Map<Integer, Integer> dialogState = new HashMap<>();

    private boolean finished;

    public MainCoopState() {}

    public MainCoopState(int chapterId) {
        this.chapterId = chapterId;
    }

    public void sawEnding(int pointId) {
        this.seenEndings.merge(pointId, 1, Integer::sum);
        this.finished = true;
    }
}
