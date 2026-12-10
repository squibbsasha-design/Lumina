package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.excels.InvestigationData;
import emu.grasscutter.data.excels.InvestigationTargetData;
import java.io.FileReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pins the Adventurer Handbook's chapter data against what a real 7.0.0 client showed on screen.
 *
 * <p>Chapter 1 reported "Investigation Progress: 0/20" with the sum of its four tasks' goals in the
 * message, which is how the reading of the chapter message was confirmed - 1 + 3 + 15 + 1 = 20. If
 * a later resource set moves those numbers this test says so, rather than the handbook quietly
 * drawing a different total.
 */
public class AdventureHandbookDataTest {
    private static final Path RESOURCES = Path.of("resources", "ExcelBinOutput");

    private static InvestigationData[] chapters;
    private static InvestigationTargetData[] tasks;

    @BeforeAll
    static void load() throws Exception {
        var chapterFile = RESOURCES.resolve("InvestigationConfigData.json");
        var taskFile = RESOURCES.resolve("InvestigationTargetConfigData.json");
        // The resource set is not part of the repository, so skip rather than fail without it.
        Assumptions.assumeTrue(Files.exists(chapterFile) && Files.exists(taskFile));

        var gson = new Gson();
        chapters = gson.fromJson(new FileReader(chapterFile.toFile()), InvestigationData[].class);
        tasks = gson.fromJson(new FileReader(taskFile.toFile()), InvestigationTargetData[].class);
    }

    @Test
    @DisplayName("The handbook's chapters and tasks load out of the 7.0 resources")
    void dataLoads() {
        assertTrue(chapters.length > 0, "no handbook chapters loaded");
        assertTrue(tasks.length > 0, "no handbook tasks loaded");

        for (var chapter : chapters) {
            assertTrue(chapter.getId() > 0, "a chapter loaded without an id");
            assertNotNull(chapter.getInvestigationType(), "chapter " + chapter.getId() + " has no type");
        }
    }

    @Test
    @DisplayName("Every task belongs to a chapter that exists")
    void tasksBelongToKnownChapters() {
        var known = Arrays.stream(chapters).map(InvestigationData::getId).collect(Collectors.toSet());

        for (var task : tasks) {
            if (task.isDisuse()) continue;
            assertTrue(
                    known.contains(task.getInvestigationId()),
                    "task " + task.getId() + " belongs to unknown chapter " + task.getInvestigationId());
        }
    }

    @Test
    @DisplayName("Chapter 1 totals the 20 the client displays")
    void chapterOneTotalsTwenty() {
        var total =
                Arrays.stream(tasks)
                        .filter(task -> !task.isDisuse())
                        .filter(task -> task.getInvestigationId() == 10001)
                        .mapToInt(InvestigationTargetData::getProgress)
                        .sum();

        assertEquals(20, total, "chapter 1 no longer sums to the 20 the client showed");
    }

    @Test
    @DisplayName("The Experience chapters' tasks all carry a quest id")
    void experienceTasksAreAddressable() {
        // The task message names a task by its quest id and carries no id of its own, so a task
        // without one cannot be addressed. Every Experience task has one; the other chapters' tasks
        // do not, which is why they cannot be reported individually from this resource set.
        var missing =
                Arrays.stream(tasks)
                        .filter(task -> !task.isDisuse())
                        .filter(task -> task.getInvestigationId() >= 10001 && task.getInvestigationId() <= 10009)
                        .filter(task -> task.getQuestId() == 0)
                        .count();

        assertEquals(0, missing, "an Experience task lost its quest id and can no longer be addressed");
    }
}
