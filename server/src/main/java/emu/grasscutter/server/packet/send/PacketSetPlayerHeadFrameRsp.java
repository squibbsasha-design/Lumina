package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetPlayerHeadFrameRspOuterClass.SetPlayerHeadFrameRsp;

public class PacketSetPlayerHeadFrameRsp extends BasePacket {

    public PacketSetPlayerHeadFrameRsp(Player player) {
        this(player, Retcode.RET_SUCC);
    }

    public PacketSetPlayerHeadFrameRsp(Player player, Retcode retcode) {
        super(PacketOpcodes.SetPlayerHeadFrameRsp);

        this.setData(
                SetPlayerHeadFrameRsp.newBuilder()
                        .setRetcode(retcode.getNumber())
                        .setProfilePicture(player.getProfilePictureProto()));
    }
}
