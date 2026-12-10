package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.expedition.ExpeditionInfo;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarExpeditionAllDataRspOuterClass.AvatarExpeditionAllDataRsp;
import java.util.*;
import java.util.stream.Collectors;

public class PacketAvatarExpeditionAllDataRsp extends BasePacket {
    /** Offered when the reward table cannot be read at all, so the guild board is never empty. */
    private static final List<Integer> FALLBACK_EXPEDITIONS =
            List.of(
                    101, 102, 103, 104, 105, 106, 201, 202, 203, 204, 205, 206, 301, 302, 303, 304, 305,
                    306);

    public PacketAvatarExpeditionAllDataRsp(
            Map<Long, ExpeditionInfo> expeditionInfo,
            int expeditionCountLimit,
            Collection<Integer> payableExpeditions) {
        super(PacketOpcodes.AvatarExpeditionAllDataRsp);

        // Offer what the server can actually pay for. This was a fixed list of 24 that included
        // 401-406, which have no entry in ExpeditionReward.json - sending a character on one of
        // those cost the character for up to twenty hours and handed back nothing at all.
        var openExpeditionList =
                payableExpeditions == null || payableExpeditions.isEmpty()
                        ? FALLBACK_EXPEDITIONS
                        : payableExpeditions.stream().sorted().toList();

        this.setData(
                AvatarExpeditionAllDataRsp.newBuilder()
                        .addAllOpenExpeditionList(openExpeditionList)
                        .setExpeditionCountLimit(expeditionCountLimit)
                        .putAllExpeditionInfoMap(
                                expeditionInfo.entrySet().stream()
                                        .collect(Collectors.toMap(e -> e.getKey(), e -> e.getValue().toProto())))
                        .build());
    }
}
