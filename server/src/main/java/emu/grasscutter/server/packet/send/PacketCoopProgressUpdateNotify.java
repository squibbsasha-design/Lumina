package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.CoopProgressUpdateNotifyOuterClass;

/** Tells the client which Hangout Event point the player is in the middle of. */
public class PacketCoopProgressUpdateNotify extends BasePacket {

    public PacketCoopProgressUpdateNotify(int curCoopPoint, boolean haveProgress) {
        super(PacketOpcodes.CoopProgressUpdateNotify);

        this.setData(
                CoopProgressUpdateNotifyOuterClass.CoopProgressUpdateNotify.newBuilder()
                        .setCurCoopPoint(curCoopPoint)
                        .setIsHaveProgress(haveProgress)
                        .build());
    }
}
