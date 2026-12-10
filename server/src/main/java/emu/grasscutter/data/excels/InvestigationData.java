package emu.grasscutter.data.excels;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import java.util.List;
import lombok.Getter;

/** One chapter of the Adventurer Handbook - the Experience and Guide pages are built out of these. */
@ResourceType(name = "InvestigationConfigData.json", loadPriority = ResourceType.LoadPriority.LOW)
@Getter
public class InvestigationData extends GameResource {
    @Getter(onMethod_ = @Override)
    private int id;

    private int cityId;
    private String investigationType;
    private int unlockLevel;
    private int rewardId;
    private boolean isRewardEmpty;
    private List<Integer> nextInvestigationIdList;
}
