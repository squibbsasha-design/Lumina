package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.InvestigationOuterClass.Investigation;
import emu.grasscutter.net.proto.PlayerInvestigationNotifyOuterClass.PlayerInvestigationNotify;
import java.util.List;

/**
 * A change to some of the handbook's chapters, rather than the whole set.
 *
 * <p>The achievement system, which this one is shaped exactly like, pairs an all-data notify with an
 * update notify, and it is the update that makes the client redraw a page it is already holding
 * data for. This is the last packet of the investigation family that has never been sent.
 */
public class PacketPlayerInvestigationNotify extends BasePacket {

    public PacketPlayerInvestigationNotify(List<Investigation> investigations) {
        super(PacketOpcodes.PlayerInvestigationNotify);

        this.setData(PlayerInvestigationNotify.newBuilder().addAllInvestigationList(investigations));
    }
}
