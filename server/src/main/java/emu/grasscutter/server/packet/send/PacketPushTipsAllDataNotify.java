package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PushTipsAllDataNotifyOuterClass;
import emu.grasscutter.net.proto.PushTipsDataOuterClass.PushTipsData;
import java.util.List;

/** Every tutorial card the player has unlocked, sent once at login. */
public class PacketPushTipsAllDataNotify extends BasePacket {

    public PacketPushTipsAllDataNotify(List<PushTipsData> tips) {
        super(PacketOpcodes.PushTipsAllDataNotify);

        this.setData(
                PushTipsAllDataNotifyOuterClass.PushTipsAllDataNotify.newBuilder()
                        .addAllPushTipsDataList(tips)
                        .build());
    }
}
