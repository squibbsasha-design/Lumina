package emu.grasscutter.game.tips;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GlobalWatcherConfigData;
import emu.grasscutter.data.excels.PushTipsConfigData;
import emu.grasscutter.game.player.BasePlayerManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.PushTipsDataOuterClass.PushTipsData;
import emu.grasscutter.server.packet.send.PacketPushTipsAllDataNotify;
import emu.grasscutter.server.packet.send.PacketPushTipsChangeNotify;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The cards the game slides in to introduce something new - an enemy the player has just met for the
 * first time among them, which is what the Archive lists under Enemies.
 *
 * <p>Nothing sent these. The client has every card's text and artwork already; what it waits for is
 * the server saying which ones the player has unlocked, so none of them ever appeared and the
 * Archive's tutorial pages stayed empty however many enemies were fought.
 *
 * <p>An enemy card is reached through a watcher: the card names a watcher, and that watcher is a
 * TRIGGER_NEW_MONSTER naming the monster. The codex already notices a monster met for the first
 * time, so that is where this hangs.
 */
public final class PushTipsManager extends BasePlayerManager {
    public PushTipsManager(Player player) {
        super(player);
    }

    private Map<Integer, Integer> states() {
        var tips = this.player.getPushTips();
        if (tips == null) {
            tips = new HashMap<>();
            this.player.setPushTips(tips);
        }
        return tips;
    }

    /** Tells the client every card this player has, all as read so none of them pops up again. */
    public void onLogin() {
        if (!emu.grasscutter.config.Configuration.GAME_OPTIONS.sendPushTips) return;

        var tips = this.states();
        if (tips.isEmpty()) return;

        var list = new ArrayList<PushTipsData>(tips.size());
        tips.keySet()
                .forEach(
                        id ->
                                list.add(
                                        PushTipsData.newBuilder()
                                                .setPushTipsId(id)
                                                .setState(PushTipsData.PushTipsState.PUSH_TIPS_STATE_READ)
                                                .build()));

        this.player.sendPacket(new PacketPushTipsAllDataNotify(list));
    }

    /**
     * Hands out the card for an enemy the player has just met for the first time.
     *
     * @param monsterId the monster met, which is also its codex id.
     */
    public void onNewMonster(int monsterId) {
        var watcherId = GlobalWatcherConfigData.getWatcherForNewMonster(monsterId);
        if (watcherId == null) return;

        var tip = findTipByWatcher(watcherId);
        if (tip == null) return;

        this.unlock(tip.getPushTipsId());
    }

    /** Marks a card unlocked and unread, which is what makes the client show it. */
    public void unlock(int pushTipsId) {
        if (!emu.grasscutter.config.Configuration.GAME_OPTIONS.sendPushTips) return;

        var tips = this.states();
        if (tips.containsKey(pushTipsId)) return; // already seen once; do not show it again

        tips.put(pushTipsId, PushTipsData.PushTipsState.PUSH_TIPS_STATE_UNREAD.getNumber());
        this.player.save();

        this.player.sendPacket(
                new PacketPushTipsChangeNotify(
                        List.of(
                                PushTipsData.newBuilder()
                                        .setPushTipsId(pushTipsId)
                                        .setState(PushTipsData.PushTipsState.PUSH_TIPS_STATE_UNREAD)
                                        .build())));

        Grasscutter.getLogger()
                .debug("[PushTips] {} unlocked card {}.", this.player.getNickname(), pushTipsId);
    }

    private static PushTipsConfigData findTipByWatcher(int watcherId) {
        for (var tip : GameData.getPushTipsConfigDataMap().values()) {
            if (tip.getWatcherId() == watcherId) return tip;
        }
        return null;
    }
}
