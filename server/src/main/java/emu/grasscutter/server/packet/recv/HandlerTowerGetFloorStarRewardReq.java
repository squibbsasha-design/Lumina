package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerGetFloorStarRewardReqOuterClass.TowerGetFloorStarRewardReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketTowerFloorRecordChangeNotify;
import emu.grasscutter.server.packet.send.PacketTowerGetFloorStarRewardRsp;

/**
 * Hands over a Spiral Abyss floor's star rewards.
 *
 * <p>The floor records already counted stars and already carried {@code floorStarRewardProgress};
 * nothing ever read them, so clearing a floor paid out nothing and the claim button did nothing.
 *
 * <p>A floor pays at three milestones - three, six and nine stars - and its three reward ids sit in
 * TowerFloorExcelConfigData. {@code floorStarRewardProgress} is how many of those milestones the
 * player has already taken, so the milestones owed are the ones between it and the star count. That
 * makes the claim idempotent: asking twice pays once, which matters because the client will re-ask
 * after a reconnect.
 */
@Opcodes(PacketOpcodes.TowerGetFloorStarRewardReq)
public class HandlerTowerGetFloorStarRewardReq extends PacketHandler {

    /** Stars per milestone, and the number of milestones a floor has. */
    private static final int STARS_PER_MILESTONE = 3;

    private static final int MILESTONES = 3;

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = TowerGetFloorStarRewardReq.parseFrom(payload);
        var floorId = req.getFloorId();
        var player = session.getPlayer();

        var floorData = GameData.getTowerFloorDataMap().get(floorId);
        var record = player.getTowerManager().getRecordMap().get(floorId);

        // Retcode 1 rather than a silent success: the client leaves the reward claimable instead of
        // greying it out over nothing handed over.
        if (floorData == null || record == null) {
            session.send(new PacketTowerGetFloorStarRewardRsp(floorId, 1));
            return;
        }

        var stars = record.getStarCount();
        var earned = Math.min(stars / STARS_PER_MILESTONE, MILESTONES);
        var claimed = record.getFloorStarRewardProgress();

        if (earned <= claimed) {
            session.send(new PacketTowerGetFloorStarRewardRsp(floorId, 1));
            return;
        }

        for (var milestone = claimed + 1; milestone <= earned; milestone++) {
            var rewardId =
                    switch (milestone) {
                        case 1 -> floorData.getRewardIdThreeStars();
                        case 2 -> floorData.getRewardIdSixStars();
                        case 3 -> floorData.getRewardIdNineStars();
                        default -> 0;
                    };
            if (rewardId <= 0) continue;

            var reward = GameData.getRewardDataMap().get(rewardId);
            if (reward == null) {
                Grasscutter.getLogger()
                        .warn("Tower floor {} milestone {} names reward {}, which does not exist.",
                                floorId, milestone, rewardId);
                continue;
            }

            reward
                    .getRewardItemList()
                    .forEach(item -> player.getInventory().addItem(item, ActionReason.TowerCommemorativeReward));
        }

        // Recorded before the reply, so a disconnect between the two cannot pay the same floor twice.
        record.setFloorStarRewardProgress(earned);
        player.save();

        session.send(new PacketTowerGetFloorStarRewardRsp(floorId));
        player.sendPacket(
                new PacketTowerFloorRecordChangeNotify(
                        floorId, stars, player.getTowerManager().canEnterScheduleFloor()));
    }
}
