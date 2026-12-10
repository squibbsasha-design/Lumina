package emu.grasscutter.data.excels.quest;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Getter;

/**
 * Which chapter a main quest belongs to, and which quests make up a chapter.
 *
 * <p>Main quests themselves are read from BinOutput, and those files carry no chapter at all - the
 * link exists only in the excel table, which nothing on the server read. So the server could not
 * answer "which quests make up chapter N", which is the one thing the hangout menu asks: it names a
 * chapter and expects the quest behind it to start.
 */
@Getter
@ResourceType(name = "MainQuestExcelConfigData.json")
public class MainQuestChapterData extends GameResource {
    /** Chapter id to its main quests, lowest id first. */
    private static final Map<Integer, List<Integer>> questsByChapter = new HashMap<>();

    @Getter(onMethod_ = @Override)
    private int id;

    private int chapterId;
    private String type;

    /**
     * The main quests of one chapter, lowest id first.
     *
     * <p>A hangout's chapter holds its branches as separate main quests; the lowest is the one it
     * opens on, and the rest are reached from inside it.
     */
    public static List<Integer> getQuestsInChapter(int chapterId) {
        return questsByChapter.getOrDefault(chapterId, List.of());
    }

    @Override
    public void onLoad() {
        if (this.chapterId <= 0) return;

        var quests = questsByChapter.computeIfAbsent(this.chapterId, c -> new ArrayList<>());
        if (quests.contains(this.id)) return; // a resource reload must not double up

        quests.add(this.id);
        Collections.sort(quests);
    }
}
