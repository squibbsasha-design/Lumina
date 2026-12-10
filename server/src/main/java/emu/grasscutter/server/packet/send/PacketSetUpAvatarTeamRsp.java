package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SetUpAvatarTeamRspOuterClass.SetUpAvatarTeamRsp;

public class PacketSetUpAvatarTeamRsp extends BasePacket {

    public PacketSetUpAvatarTeamRsp(Player player, int teamId, TeamInfo teamInfo) {
        super(PacketOpcodes.SetUpAvatarTeamRsp);

        int maskedTeamId = (teamId - 65504) ^ 27354;
        long maskedCurAvatarGuid = (player.getTeamManager().getCurrentCharacterGuid() + 3667L) ^ 14049L;
        int maskedRetcode = (0 - 51228) ^ 9379;

        SetUpAvatarTeamRsp.Builder proto =
                SetUpAvatarTeamRsp.newBuilder()
                        .setTeamId(maskedTeamId)
                        .setCurAvatarGuid(maskedCurAvatarGuid)
                        .setRetcode(maskedRetcode);

        for (int avatarId : teamInfo.getAvatars()) {
            // A team can name an avatar the player does not own - a trial character lent by a
            // quest and taken back again leaves its id behind. Skipping it costs one slot in the
            // reply; dereferencing it throws, the reply never goes out, and the party screen hangs
            // waiting for it. AvatarTeam.toProto skips the same case.
            var avatar = player.getAvatars().getAvatarById(avatarId);
            if (avatar == null) continue;

            proto.addAvatarTeamGuidList(avatar.getGuid());
        }

        this.setData(proto);
    }
}
