package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TakePlayerLevelRewardReqOuterClass.TakePlayerLevelRewardReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.*;

@Opcodes(PacketOpcodes.TakePlayerLevelRewardReq)
public class HandlerTakePlayerLevelRewardReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        Player player = session.getPlayer();
        synchronized (player) {
            TakePlayerLevelRewardReq req = TakePlayerLevelRewardReq.parseFrom(payload);
            int level = req.getLevel();

            // Every way out of here answers the client. A claim this server would not honour used to
            // return without sending anything - an Adventure Rank already collected, a rank with no
            // reward behind it, a rank the level table does not cover - and the handbook sat on the
            // spinner waiting for a reply that was never coming. The rsp carries a failure retcode
            // for exactly this, but the old code returned before it could be built.
            var levelData = GameData.getPlayerLevelDataMap().get(level);
            int rewardId = levelData == null ? 0 : levelData.getRewardId();
            var rewardData = rewardId == 0 ? null : GameData.getRewardDataMap().get(rewardId);
            var rewardedLevels = player.getRewardedLevels();

            if (rewardData == null || rewardedLevels.contains(level) || player.getLevel() < level) {
                Grasscutter.getLogger()
                        .debug(
                                "Player {} cannot claim the rank {} reward (reward {}, already taken: {}).",
                                player.getUid(),
                                level,
                                rewardId,
                                rewardedLevels.contains(level));
                session.send(new PacketTakePlayerLevelRewardRsp(level, 0));
                return;
            }

            player
                    .getInventory()
                    .addItemParamDatas(rewardData.getRewardItemList(), ActionReason.PlayerUpgradeReward);
            rewardedLevels.add(level);
            player.setRewardedLevels(rewardedLevels);
            player.save();

            session.send(new PacketTakePlayerLevelRewardRsp(level, rewardId));
            // Restate the whole set, so the handbook's list of collected ranks cannot drift from the
            // server's if a rsp is missed.
            session.send(new PacketPlayerLevelRewardUpdateNotify(rewardedLevels));
        }
    }
}
