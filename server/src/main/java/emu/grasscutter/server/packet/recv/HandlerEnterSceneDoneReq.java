package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.EnterSceneDoneReqOuterClass.EnterSceneDoneReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.ChangeHpDebtsReasonOuterClass;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass;
import emu.grasscutter.server.packet.send.PacketEntityFightPropChangeReasonNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.*;

@Opcodes(PacketOpcodes.EnterSceneDoneReq)
public class HandlerEnterSceneDoneReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        EnterSceneDoneReq req = EnterSceneDoneReq.parseFrom(payload);

        var player = session.getPlayer();

        // Finished loading
        player.setSceneLoadState(SceneLoadState.LOADED);

        // Done

        session.send(new PacketPlayerTimeNotify(player)); // Probably not the right place

        // Spawn player in world
        player.getScene().spawnPlayer(player);

        // Spawn other entites already in world
        player.getScene().showOtherEntities(player);

        // Stygian Onslaught: the ley line challenge entrance near Liyue Harbor (scene 3).
        var stygianScene = player.getScene();
        if (stygianScene != null && stygianScene.getId() == 3) {
            boolean alreadySpawned =
                    stygianScene.getEntities().values().stream()
                            .filter(e -> e instanceof emu.grasscutter.game.entity.EntityGadget)
                            .map(e -> (emu.grasscutter.game.entity.EntityGadget) e)
                            .anyMatch(g -> g.getGadgetId() == 73051004);

            if (!alreadySpawned) {
                var pos = new emu.grasscutter.game.world.Position(980.627f, 260.567f, -194.518f);
                var rot = new emu.grasscutter.game.world.Position(0f, 200.0f, 0f);

                var entity = new emu.grasscutter.game.entity.EntityGadget(stygianScene, 73051004, pos, rot);
                entity.setGroupId(133105039);
                entity.setConfigId(39001);
                entity.setState(201); // 201 = Active Leyline Challenge State

                stygianScene.addEntity(entity);
            }
        }

        // Locations
        session.send(new PacketWorldPlayerLocationNotify(player.getWorld()));
        session.send(new PacketScenePlayerLocationNotify(player.getScene()));
        session.send(new PacketWorldPlayerRTTNotify(player.getWorld()));
        var avatarEntity = player.getTeamManager().getCurrentAvatarEntity();
        float currentHpDebts = avatarEntity.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP_DEBTS);
        if (currentHpDebts > 0.0f) {
            avatarEntity.getWorld().broadcastPacket(new PacketEntityFightPropChangeReasonNotify(avatarEntity, FightProperty.FIGHT_PROP_CUR_HP_DEBTS, currentHpDebts, PropChangeReasonOuterClass.PropChangeReason.PropChangeReason_PROP_CHANGE_NONE, ChangeHpDebtsReasonOuterClass.ChangeHpDebtsReason.CHANGE_HP_DEBTS_REASON_CHANGE_HP_DEBTS_NONE));
        }
        // spawn NPC
        player.getScene().loadNpcForPlayerEnter(player);
        player.getScene().spawnStatueGadgets();

        // notify client to load the npc for quest
        var questGroupSuites = player.getQuestManager().getSceneGroupSuite(player.getSceneId());

        player.getScene().loadGroupForQuest(questGroupSuites);
        Grasscutter.getLogger()
                .trace("Loaded Scene {} Quest(s) Groupsuite(s): {}", player.getSceneId(), questGroupSuites);
        session.send(new PacketGroupSuiteNotify(questGroupSuites));

        // Commission monsters live in dynamic groups exactly like the quest ones above, and nothing
        // else brings them in: generation only loads them when the player already happens to be
        // standing in Teyvat with a live scene, which is never true at login. Without this the
        // commission is issued and tracked but its monsters never spawn.
        var dailyTaskManager = player.getDailyTaskManager();
        if (dailyTaskManager != null) {
            dailyTaskManager.loadActiveGroups(player.getScene());
        }

        // Reset timer for sending player locations
        player.resetSendPlayerLocTime();

        // Rsp
        session.send(new PacketEnterSceneDoneRsp(player));
    }
}
