package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerGetFloorStarRewardRspOuterClass.TowerGetFloorStarRewardRsp;

public class PacketTowerGetFloorStarRewardRsp extends BasePacket {

    public PacketTowerGetFloorStarRewardRsp(int floorId) {
        this(floorId, 0);
    }

    /**
     * @param retcode 0 on success. A non-zero value makes the client put the reward back rather than
     *     leave it looking claimed when nothing was handed over.
     */
    public PacketTowerGetFloorStarRewardRsp(int floorId, int retcode) {
        super(PacketOpcodes.TowerGetFloorStarRewardRsp);

        this.setData(
                TowerGetFloorStarRewardRsp.newBuilder().setFloorId(floorId).setRetcode(retcode).build());
    }
}
