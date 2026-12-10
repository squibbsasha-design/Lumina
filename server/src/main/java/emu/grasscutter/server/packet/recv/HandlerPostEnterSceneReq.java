package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PostEnterSceneReqOuterClass.PostEnterSceneReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketCutsceneBeginNotify;
import emu.grasscutter.server.packet.send.PacketPostEnterSceneRsp;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

@Opcodes(PacketOpcodes.PostEnterSceneReq)
public class HandlerPostEnterSceneReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        PostEnterSceneReq req = PostEnterSceneReq.parseFrom(payload);
                
        var player = session.getPlayer();
        var scene = player.getScene();
        var questManager = player.getQuestManager();

        switch (session.getPlayer().getScene().getSceneType()) {
            case SCENE_ROOM -> questManager.queueEvent(
                    QuestContent.QUEST_CONTENT_ENTER_ROOM, scene.getId(), 0);
            case SCENE_WORLD -> {
                questManager.queueEvent(QuestContent.QUEST_CONTENT_ENTER_MY_WORLD, scene.getId());
                questManager.queueEvent(QuestContent.QUEST_CONTENT_ENTER_MY_WORLD_SCENE, scene.getId());
            }
            case SCENE_DUNGEON -> {
                var dungeonManager = scene.getDungeonManager();
                if (dungeonManager != null) dungeonManager.startDungeon();
            }
        }
        questManager.queueEvent(QuestContent.QUEST_CONTENT_LEAVE_SCENE, scene.getPrevScene());

        session.send(new PacketPostEnterSceneRsp(session.getPlayer()));

        // Stygian Onslaught: the arena gallery packets are pushed once the client finished loading
        // (official sends them around PostEnterScene).
        if (player.getStygianOnslaughtManager() != null) {
            player.getStygianOnslaughtManager().onPostEnterScene();
        }

        this.sendAdventurerHandbook(player);
        this.playOpeningCutscene(player);

        // REL7.0: the widget id survives the database round trip, but the active HUD widget state
        // sent during Player.onLogin() is lost while the client finishes loading the scene, so the
        // active quick-use slot is re-applied only once PostEnterScene has completed.
        this.restoreActiveWidget(session, player);
    }

    private void restoreActiveWidget(GameSession session, emu.grasscutter.game.player.Player player) {
        int materialId = player.getWidgetId();
        if (materialId <= 0) {
            return;
        }

        // Replay the same client-visible quick-use transition the inventory-equip and Quick Swap
        // paths use, then follow it with the authoritative state snapshots. Persistence is already
        // correct, so nothing is saved here.
        session.send(
                new emu.grasscutter.server.packet.send.PacketWidgetSlotChangeNotify(
                        emu.grasscutter.net.proto.WidgetSlotOpOuterClass.WidgetSlotOp.WidgetSlotOp_DETACH));
        session.send(new emu.grasscutter.server.packet.send.PacketWidgetSlotChangeNotify(materialId));
        session.send(new emu.grasscutter.server.packet.send.PacketGetWidgetSlotRsp(player));
        session.send(new emu.grasscutter.server.packet.send.PacketAllWidgetDataNotify(player));
    }

    /** Send Renewed's sandbox Handbook after scene entry; Archive is a separate system. */
    private void sendAdventurerHandbook(emu.grasscutter.game.player.Player player) {
        player.getInvestigationManager().onPlayerLogin();
        player.sendPacket(new emu.grasscutter.server.packet.send.PacketCodexDataFullNotify(player));
    }

    /** Fired here rather than at login: a cutscene sent before the scene is up is discarded. */
    private void playOpeningCutscene(emu.grasscutter.game.player.Player player) {
        int cutscene = GAME_OPTIONS.firstLoginCutscene;
        if (GAME_OPTIONS.disableCutscenes || cutscene <= 0 || player.isPlayedFirstLoginCutscene()) return;

        player.setPlayedFirstLoginCutscene(true);
        player.save();
        player.sendPacket(new PacketCutsceneBeginNotify(cutscene));
    }
}