package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.game.GameSession.SessionState;
import emu.grasscutter.server.packet.send.*;

import static emu.grasscutter.config.Configuration.GAME_INFO;
import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

@Opcodes(PacketOpcodes.PlayerLoginReq)
public class HandlerPlayerLoginReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        if (session.getAccount() == null) {
            session.close();
            return;
        }

        Player player = session.getPlayer();
        var intro = GAME_OPTIONS.newAccountIntro;

        if (player.getAvatars().getAvatarCount() == 0 && intro.enabled) {
            // Leaving the account empty is the whole point: the client only runs creation while it
            // has nothing to load. onLogin is deliberately not called, so the session stays in
            // PICKING_CHARACTER, the state the router demands before it accepts SetPlayerBornDataReq.
            session.setState(SessionState.PICKING_CHARACTER);

            var notifyCmdId =
                    intro.doSetPlayerBornDataNotify > 0
                            ? intro.doSetPlayerBornDataNotify
                            : PacketOpcodes.DoSetPlayerBornDataNotify;
            session.send(new BasePacket(notifyCmdId));

            Grasscutter.getLogger()
                    .info(
                            "[intro] new account, asking the client to run character creation (notify cmdId={}).",
                            notifyCmdId);

            session.send(new PacketPlayerLoginRsp(session));
            this.scheduleFallback(session, player);
            return;
        }

        if (player.getAvatars().getAvatarCount() == 0) {
            createDefaultTraveler(player);
        }

        player.onLogin();
        session.send(new PacketPlayerLoginRsp(session));

        // The official server pushes the full activity list right after PlayerLoginRsp; the 7.0
        // client never sends GetActivityInfoReq itself, so without this push it never receives
        // activity detail data and shows event modes (Stygian Onslaught) closed.
        session.send(new PacketGetActivityInfoRsp(player.getActivityManager()));
    }

    /**
     * Rescues an account the client never ran creation for.
     *
     * <p>The trigger for that screen is DoSetPlayerBornDataNotify. Should a later client change
     * that CmdId, a client that is never told would sit on a white screen forever, so this hands out
     * the default Traveler rather than leaving the account stuck. One tick is one second.
     */
    private void scheduleFallback(GameSession session, Player player) {
        int seconds = GAME_OPTIONS.newAccountIntro.fallbackSeconds;
        if (seconds <= 0) return;

        // The scheduler counts ticks, not seconds. At the default 200ms tick that made this fire
        // five times sooner than it said - "300 seconds" was a minute - and a minute is not enough
        // to watch the opening, meet the twins and type a name, so the server took the choice away
        // mid-creation and logged the account in as a default Traveler.
        var ticks = Math.max(1, (int) (seconds * 1000L / Math.max(1, GAME_INFO.tickRateMs)));

        Grasscutter.getGameServer()
                .getScheduler()
                .scheduleDelayedTask(
                        () -> {
                            if (session.getState() != SessionState.PICKING_CHARACTER) return;
                            if (player.getAvatars().getAvatarCount() > 0) return;

                            Grasscutter.getLogger()
                                    .warn(
                                            "[intro] no character creation after {}s; making the default Traveler and"
                                                    + " closing the session so the next login is a normal one.",
                                            seconds);

                            // Logging the account in from here is what left a client that was still
                            // on the creation screen with a character it could not control: it never
                            // saw a normal login for that avatar, so it would not even attack. The
                            // account is given its Traveler and the session is dropped instead, which
                            // costs the player one reconnect and leaves everything consistent.
                            createDefaultTraveler(player);
                            player.save();
                            session.close();
                        },
                        ticks);
    }

    private static void createDefaultTraveler(Player player) {
        int avatarId = 10000007;
        Avatar mainCharacter = new Avatar(avatarId);

        if (!GAME_OPTIONS.questing.enabled) {
            mainCharacter.setSkillDepotData(GameData.getAvatarSkillDepotDataMap().get(704));
        }

        player.addAvatar(mainCharacter, false);
        player.setMainCharacterId(avatarId);
        player.setHeadImage(avatarId);
        player.getTeamManager().getCurrentSinglePlayerTeamInfo().getAvatars().add(avatarId);
        player.save();
    }
}
