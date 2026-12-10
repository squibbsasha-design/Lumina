package emu.grasscutter.data.excels;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

/**
 * One task inside a handbook chapter.
 *
 * <p>`progress` is the goal, not the amount done - "unlock 15 waypoints" is one target with a
 * progress of 15. The `questId` is from the client's own investigation numbering and matches
 * nothing in the quest tables, which is why the server cannot count these off on its own.
 */
@ResourceType(
        name = "InvestigationTargetConfigData.json",
        loadPriority = ResourceType.LoadPriority.LOW)
@Getter
public class InvestigationTargetData extends GameResource {
    @Getter(onMethod_ = @Override)
    private int id;

    private int investigationId;
    private int questId;
    private int progress;
    private int rewardId;
    private int sortOrder;
    private boolean isDisuse;
}
