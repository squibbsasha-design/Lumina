package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ClientSetGameTimeRspOuterClass.ClientSetGameTimeRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketClientSetGameTimeRsp extends BasePacket {

    public PacketClientSetGameTimeRsp(Player player, int gameTime, int clientGameTime) {
        this(player, gameTime, clientGameTime, Retcode.RET_SUCC);
    }

    public PacketClientSetGameTimeRsp(
            Player player, int gameTime, int clientGameTime, Retcode retcode) {
        super(PacketOpcodes.ClientSetGameTimeRsp);

        this.setData(
                ClientSetGameTimeRsp.newBuilder()
                        // The time that was asked for, echoed back. Reporting the world's own clock
                        // instead hands back a value a minute or two adrift, and the menu waits for
                        // a confirmation matching what it requested.
                        .setGameTime(gameTime)
                        .setClientGameTime(clientGameTime)
                        .setRetcode(retcode.getNumber()));
    }
}
