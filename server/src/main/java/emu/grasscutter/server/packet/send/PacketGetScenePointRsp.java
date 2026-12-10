package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetScenePointRspOuterClass.GetScenePointRsp;
import it.unimi.dsi.fastutil.ints.IntArrayList;

public class PacketGetScenePointRsp extends BasePacket {

    public PacketGetScenePointRsp(Player player, int sceneId) {
        super(PacketOpcodes.GetScenePointRsp);

        GetScenePointRsp.Builder p = GetScenePointRsp.newBuilder().setSceneId(sceneId);

        var unlockedPoints = player.getUnlockedScenePoints(sceneId);

        // A doorway into an interior is not something the player discovers - the Cathedral's door is
        // open the first time you walk up to it. The point data says so with unlocked=true, and 85
        // doors across the world carry it. The server was reporting only what the player had stored,
        // so those doors came back locked and the client offered no interaction: no F prompt, and
        // PersonalSceneJumpReq never sent.
        //
        // Deliberately narrow. Only points that lead somewhere (tranSceneId) are considered, so the
        // 1670 waypoints and dungeon entries that also carry unlocked=true are left exactly as they
        // were - opening those would hand out teleports the player never earned and mark statues as
        // already visited, which is the failure the note below was written about.
        var effectiveUnlocked = new IntArrayList(unlockedPoints);
        GameData.getScenePointEntryMap()
                .forEach(
                        (key, entry) -> {
                            if ((key >> 16) != sceneId) return;

                            var point = entry.getPointData();
                            if (point == null || !point.isSceneJumpPoint() || !point.isUnlocked()) return;

                            var pointId = key & 0xFFFF;
                            if (!effectiveUnlocked.contains(pointId)) effectiveUnlocked.add(pointId);
                        });

        // The blanket unlock is a fallback for a server whose scene point data failed to load - with no
        // point table there is no way to tell a real point from a made-up one, so everything is opened
        // rather than stranding the player. It must NOT key off an empty unlocked list: a player who
        // has legitimately unlocked nothing yet is the normal starting state, not a broken server, and
        // handing them every point is what silently marks every statue as already visited.
        if (GameData.getScenePointIdList().isEmpty()) {
            for (int i = 1; i < 1000; i++) {
                p.addUnlockedPointList(i);
                p.addUnhidePointList(i);
            }
        } else {
            p.addAllUnlockedPointList(effectiveUnlocked);
            p.addAllUnhidePointList(effectiveUnlocked);
        }

        // Areas 1..8 used to be hardcoded here. Those are Mondstadt's and Liyue's, so every statue in
        // both regions was reported as already claimed no matter what the player had actually done -
        // and a statue with nothing left to give offers no interaction at all. Send what the player
        // really holds; worshipping a statue unlocks its area through the statue subquest as normal.
        p.addAllUnlockAreaList(player.getUnlockedSceneAreas(sceneId));

        // locked_point_list has never been populated. It is the counterpart to unlocked_point_list,
        // and leaving it empty asserts that nothing in the scene is locked - which is why a statue the
        // server considers unclaimed still offers the player no ceremony: the client was told there
        // was nothing left to claim. Name every point of this scene the player has not unlocked.
        var locked = new IntArrayList();
        for (var entry : GameData.getScenePointEntryMap().entrySet()) {
            if ((entry.getKey() >> 16) != sceneId) continue;

            var pointId = entry.getKey() & 0xFFFF;
            // effectiveUnlocked, not the stored list: a door reported as both unlocked and locked
            // leaves the client to pick, and it picks locked.
            if (!effectiveUnlocked.contains(pointId)) locked.add(pointId);
        }
        p.addAllLockedPointList(locked);

        this.setData(p);
    }
}
