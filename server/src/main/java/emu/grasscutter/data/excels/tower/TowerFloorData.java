package emu.grasscutter.data.excels.tower;

import emu.grasscutter.data.*;
import lombok.Getter;

@ResourceType(name = "TowerFloorExcelConfigData.json")
@Getter
public class TowerFloorData extends GameResource {
    private int floorId;
    private int floorIndex;
    private int levelGroupId;
    private int overrideMonsterLevel;
    private int teamNum;
    private int floorLevelConfigId;

    // The three star milestones a floor pays out at. Shipped in TowerFloorExcelConfigData all along
    // and never read, which is why clearing a floor granted nothing: the reward ids were sitting in
    // the resource file with no field to land in. Floors also carry Five/Ten/FifteenStars variants
    // for the modes that score that way; the Spiral Abyss uses these three.
    private int rewardIdThreeStars;
    private int rewardIdSixStars;
    private int rewardIdNineStars;

    @Override
    public int getId() {
        return this.floorId;
    }
}
