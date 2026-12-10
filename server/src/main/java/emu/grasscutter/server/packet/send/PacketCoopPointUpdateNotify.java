package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.CoopPointOuterClass.CoopPoint;
import emu.grasscutter.net.proto.CoopPointUpdateNotifyOuterClass;

/** Tells the client how one Hangout Event point now stands. */
public class PacketCoopPointUpdateNotify extends BasePacket {

    public PacketCoopPointUpdateNotify(CoopPoint point) {
        super(PacketOpcodes.CoopPointUpdateNotify);

        this.setData(
                CoopPointUpdateNotifyOuterClass.CoopPointUpdateNotify.newBuilder()
                        .setCoopPoint(point)
                        .build());
    }
}
