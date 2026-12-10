package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.InvestigationTargetOuterClass.InvestigationTarget;
import emu.grasscutter.net.proto.PlayerInvestigationTargetNotifyOuterClass.PlayerInvestigationTargetNotify;
import java.util.List;

/**
 * The handbook's task rows on their own.
 *
 * <p>The all-info notify carries a task list of its own, but the client may take its rows from this
 * one instead - there is no way to tell from the dump which list it reads, so both can be sent.
 */
public class PacketPlayerInvestigationTargetNotify extends BasePacket {

    public PacketPlayerInvestigationTargetNotify(List<InvestigationTarget> targets) {
        super(PacketOpcodes.PlayerInvestigationTargetNotify);

        this.setData(PlayerInvestigationTargetNotify.newBuilder().addAllInvestigationTargetList(targets));
    }
}
