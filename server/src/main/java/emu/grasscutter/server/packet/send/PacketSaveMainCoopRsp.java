package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SaveMainCoopRspOuterClass;
import java.util.List;

/** Acknowledges a Hangout Event save point, and tells the client every one reached so far. */
public class PacketSaveMainCoopRsp extends BasePacket {

    public PacketSaveMainCoopRsp(int chapterId, List<Integer> savePointIds) {
        super(PacketOpcodes.SaveMainCoopRsp);

        var proto =
                SaveMainCoopRspOuterClass.SaveMainCoopRsp.newBuilder()
                        .setId(chapterId)
                        .addAllSavePointIdList(savePointIds)
                        .build();

        this.setData(proto);
    }
}
