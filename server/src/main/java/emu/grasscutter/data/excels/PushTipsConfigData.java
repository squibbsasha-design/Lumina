package emu.grasscutter.data.excels;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

/**
 * One card in the Archive's Tutorials list - including the 156 that introduce an enemy the first
 * time the player meets one.
 *
 * <p>A tip is handed out by its watcher: for an enemy card that is a TRIGGER_NEW_MONSTER watcher
 * naming the monster, which is why {@link GlobalWatcherConfigData} is loaded alongside this.
 */
@Getter
@ResourceType(name = "PushTipsConfigData.json")
public class PushTipsConfigData extends GameResource {
    private int pushTipsId;
    private int watcherId;
    private int tutorialId;
    private String codexType;
    private String pushTipsType;

    @Override
    public int getId() {
        return this.pushTipsId;
    }
}
