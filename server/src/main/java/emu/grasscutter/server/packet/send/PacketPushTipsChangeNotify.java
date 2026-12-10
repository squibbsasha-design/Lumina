package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PushTipsChangeNotifyOuterClass;
import emu.grasscutter.net.proto.PushTipsDataOuterClass.PushTipsData;
import java.util.List;

/** A tutorial card the player has just unlocked - this is what slides in on screen. */
public class PacketPushTipsChangeNotify extends BasePacket {

    public PacketPushTipsChangeNotify(List<PushTipsData> tips) {
        super(PacketOpcodes.PushTipsChangeNotify);

        this.setData(
                PushTipsChangeNotifyOuterClass.PushTipsChangeNotify.newBuilder()
                        .addAllPushTipsDataList(tips)
                        .build());
    }
}
