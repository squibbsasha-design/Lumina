package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SetUpAvatarTeamReqOuterClass.SetUpAvatarTeamReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSetUpAvatarTeamRsp;

@Opcodes(PacketOpcodes.SetUpAvatarTeamReq)
public class HandlerSetUpAvatarTeamReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SetUpAvatarTeamReq req = SetUpAvatarTeamReq.parseFrom(payload);

        var player = session.getPlayer();
        var teamManager = player.getTeamManager();

        // The client sends the team id plain. ChooseCurAvatarTeamReq and ChangeTeamNameReq both
        // index getTeams() with the value straight off the packet, and both work, so this one is
        // no different. An id this player has no team for means editing the team in use.
        int teamId = req.getTeamId();
        if (!teamManager.getTeams().containsKey(teamId)) {
            teamId = teamManager.getCurrentTeamId();
        }

        // On success setupAvatarTeam answers on its own, through addAvatarsToTeam, and sending a
        // second reply for the one request is what the client reads as a failed edit. It is only
        // a rejection - a duplicate avatar, an unknown guid, a team over the size limit - that
        // leaves the request unanswered, and with no reply at all the party screen hangs until the
        // client gives up with a connection timeout. Answer that case with the team as it still
        // stands so the screen redraws the old party instead of waiting.
        if (!teamManager.setupAvatarTeam(teamId, req.getAvatarTeamGuidListList())) {
            var teamInfo = teamManager.getTeams().get(teamId);
            if (teamInfo == null) teamInfo = teamManager.getCurrentTeamInfo();
            if (teamInfo != null) {
                session.send(new PacketSetUpAvatarTeamRsp(player, teamId, teamInfo));
            }
        }
    }
}
