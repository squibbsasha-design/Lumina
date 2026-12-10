package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarChangeTraceEffectNotifyOuterClass.AvatarChangeTraceEffectNotify;

/** Tells everyone in the world that a character's echo changed. */
public class PacketAvatarChangeTraceEffectNotify extends BasePacket {

    public PacketAvatarChangeTraceEffectNotify(EntityAvatar entity) {
        super(PacketOpcodes.AvatarChangeTraceEffectNotify);

        this.setData(
                AvatarChangeTraceEffectNotify.newBuilder().setEntityInfo(entity.toProto()).build());
    }
}
