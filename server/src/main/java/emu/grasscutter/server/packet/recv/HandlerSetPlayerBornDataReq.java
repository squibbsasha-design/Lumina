package emu.grasscutter.server.packet.recv;

import static emu.grasscutter.config.Configuration.*;

import emu.grasscutter.*;
import emu.grasscutter.command.commands.SendMailCommand.MailBuilder;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.mail.Mail;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SetPlayerBornDataReqOuterClass.SetPlayerBornDataReq;
import emu.grasscutter.server.game.GameSession;
import java.util.Arrays;

@Opcodes(PacketOpcodes.SetPlayerBornDataReq)
public class HandlerSetPlayerBornDataReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SetPlayerBornDataReq req = SetPlayerBornDataReq.parseFrom(payload);

        // Sanity checks
        int avatarId = req.getAvatarId();
        int startingSkillDepot;
        if (avatarId == GameConstants.MAIN_CHARACTER_MALE) {
            startingSkillDepot = 504;
        } else if (avatarId == GameConstants.MAIN_CHARACTER_FEMALE) {
            startingSkillDepot = 704;
        } else {
            return;
        }

        // Make sure resources folder is set
        if (!GameData.getAvatarDataMap().containsKey(avatarId)) {
            Grasscutter.getLogger()
                    .error("No avatar data found! Please check your ExcelBinOutput folder.");
            session.close();
            return;
        }

        // Get player object
        Player player = session.getPlayer();
        player.setNickname(req.getNickName());

        // Create avatar
        if (player.getAvatars().getAvatarCount() == 0) {
            Avatar mainCharacter = new Avatar(avatarId);

            // Check if the default Anemo skill should be given.
            if (!GAME_OPTIONS.questing.enabled) {
                mainCharacter.setSkillDepotData(
                        GameData.getAvatarSkillDepotDataMap().get(startingSkillDepot));
            }

            // Manually handle adding to team
            player.addAvatar(mainCharacter, false);
            player.setMainCharacterId(avatarId);
            player.setHeadImage(avatarId);
            player
                    .getTeamManager()
                    .getCurrentSinglePlayerTeamInfo()
                    .getAvatars()
                    .add(mainCharacter.getAvatarId());
            player.save(); // TODO save player team in different object
        } else {
            // The account already has a character - the fallback got there first, or this is a
            // second copy of the request. Answering anyway matters: returning in silence leaves the
            // client waiting on a reply that never comes, which it shows as the connection dropping
            // the moment you choose a twin.
            Grasscutter.getLogger()
                    .warn(
                            "[intro] {} chose avatar {} but the account already has a character;"
                                    + " acknowledging so the client is not left waiting.",
                            req.getNickName(),
                            avatarId);

            var lateRsp = GAME_OPTIONS.newAccountIntro.setPlayerBornDataRsp;
            session.send(
                    new BasePacket(lateRsp > 0 ? lateRsp : PacketOpcodes.SetPlayerBornDataRsp));
            return;
        }

        // Login done
        session.getPlayer().onLogin();

        // Born resp packet. Empty is a valid success - retcode defaults to 0 - so the CmdId is the
        // only thing this needs, and PacketOpcodes has no 7.0 entry for it.
        int rspCmdId = GAME_OPTIONS.newAccountIntro.setPlayerBornDataRsp;
        Grasscutter.getLogger()
                .info("[intro] character creation finished: {} picked avatar {} (rsp cmdId={}).",
                        req.getNickName(), avatarId, rspCmdId > 0 ? rspCmdId : "unsent");
        if (rspCmdId > 0) session.send(new BasePacket(rspCmdId));
        else session.send(new BasePacket(PacketOpcodes.SetPlayerBornDataRsp));

        // A normal login pushes the activity list right after PlayerLoginRsp, and this flow left
        // before reaching that. Without it a brand new account finds every event mode closed.
        session.send(
                new emu.grasscutter.server.packet.send.PacketGetActivityInfoRsp(
                        player.getActivityManager()));

        // Default mail
        var welcomeMail = GAME_INFO.joinOptions.welcomeMail;
        MailBuilder mailBuilder = new MailBuilder(player.getUid(), new Mail());
        mailBuilder.mail.mailContent.title = welcomeMail.title;
        mailBuilder.mail.mailContent.sender = welcomeMail.sender;
        // Please credit Grasscutter if changing something here. We don't condone commercial use of the
        // project.
        mailBuilder.mail.mailContent.content =
                welcomeMail.content
                        + "\n<type=\"browser\" text=\"GitHub\" href=\"https://github.com/Grasscutters/Grasscutter\"/>";
        mailBuilder.mail.itemList.addAll(Arrays.asList(welcomeMail.items));
        mailBuilder.mail.importance = 1;
        player.sendMail(mailBuilder.mail);
    }
}
