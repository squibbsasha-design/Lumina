package emu.grasscutter.data.excels;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Getter;

/**
 * The watchers the game uses to notice things happening - meeting a new enemy among them.
 *
 * <p>Only TRIGGER_NEW_MONSTER is indexed here, by the monster it names, because that is the one the
 * enemy cards in the Archive hang off.
 */
@Getter
@ResourceType(name = "GlobalWatcherConfigData.json")
public class GlobalWatcherConfigData extends GameResource {
    /** Monster id to the watcher that fires when it is first met. */
    private static final Map<Integer, Integer> watcherByNewMonster = new HashMap<>();

    @Getter(onMethod_ = @Override)
    private int id;

    private TriggerConfig triggerConfig;
    private int progress;

    public static Integer getWatcherForNewMonster(int monsterId) {
        return watcherByNewMonster.get(monsterId);
    }

    @Override
    public void onLoad() {
        if (this.triggerConfig == null
                || !"TRIGGER_NEW_MONSTER".equals(this.triggerConfig.getTriggerType())
                || this.triggerConfig.getParamList() == null
                || this.triggerConfig.getParamList().isEmpty()) {
            return;
        }

        var param = this.triggerConfig.getParamList().get(0);
        if (param == null || param.isBlank()) return;

        try {
            watcherByNewMonster.put(Integer.parseInt(param.trim()), this.id);
        } catch (NumberFormatException ignored) {
            // A watcher that names something other than a single monster is not ours to index.
        }
    }

    @Getter
    public static class TriggerConfig {
        private String triggerType;
        private List<String> paramList;
    }
}
