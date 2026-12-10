package emu.grasscutter.data.excels;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

/** One selectable frame around a profile picture. */
@ResourceType(name = "ProfileFrameExcelConfigData.json")
@Getter
public class ProfileFrameData extends GameResource {
    @Getter(onMethod_ = @Override)
    private int id;

    private int groupId;
    private int priority;
}
