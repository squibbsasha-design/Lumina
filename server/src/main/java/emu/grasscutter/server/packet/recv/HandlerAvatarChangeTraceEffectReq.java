package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarChangeTraceEffectReqOuterClass.AvatarChangeTraceEffectReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAvatarChangeTraceEffectRsp;

@Opcodes(PacketOpcodes.AvatarChangeTraceEffectReq)
public class HandlerAvatarChangeTraceEffectReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = AvatarChangeTraceEffectReq.parseFrom(payload);

        boolean success =
                session
                        .getPlayer()
                        .getAvatars()
                        .changeTraceEffect(req.getAvatarGuid(), req.getTraceEffectId());

        // Answer either way. A refused change - an echo this account has not been given, or an
        // avatar guid that means nothing - used to send nothing at all, and a request with no reply
        // is a button that does nothing when pressed. The rsp has a failure form for exactly this
        // and it was never being used.
        session.send(
                success
                        ? new PacketAvatarChangeTraceEffectRsp(req.getAvatarGuid(), req.getTraceEffectId())
                        : new PacketAvatarChangeTraceEffectRsp());
    }
}
