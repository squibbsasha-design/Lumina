package emu.grasscutter.server.packet.send;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.*;

public class PacketGetDailyDungeonEntryInfoRsp extends BasePacket {

    private final Player player;

    public PacketGetDailyDungeonEntryInfoRsp(Player player, Integer sceneID) {
        super(PacketOpcodes.GetDailyDungeonEntryInfoRsp);
        this.player = player;

        var resp = GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp.newBuilder();

        for (var info :
                GameData.getDungeonEntryDataMap().values().stream()
                        // The excel marks which entries belong in the handbook, and only a third of
                        // them do. Every entry for the scene was being sent instead, so the domain
                        // list came back padded with event, trial and one-off entries that the data
                        // says to keep out of the book.
                        .filter(DungeonEntryData::isShowInAdvHandbook)
                        .filter(d -> d.getSceneId() == sceneID)
                        .map(this::getDungonEntryInfo)
                        .toList()) resp.addDailyDungeonInfoList(info);

        // Temporary, until the Domains tab is confirmed working: say what the client asked for and
        // what went back. An empty list here and an empty tab on screen are the same fact, and
        // there is no other way to tell whether the scene the client asks about is the scene the
        // entries are filed under.
        Grasscutter.getLogger()
                .info(
                        "Adventurer Handbook domains: client asked for scene {}, sent {} entries.",
                        sceneID,
                        resp.getDailyDungeonInfoListCount());

        this.setData(resp.build());
    }

    private DailyDungeonEntryInfoOuterClass.DailyDungeonEntryInfo getDungonEntryInfo(
            DungeonEntryData data) {
        var builder = DailyDungeonEntryInfoOuterClass.DailyDungeonEntryInfo.newBuilder();
        builder.setDungeonEntryId(data.getDungeonEntryId());
        builder.setDungeonEntryConfigId(data.getId());

        var recommended = this.recommendedDungeon(data);
        if (recommended != 0) {
            builder.setRecommendDungeonEntryInfo(
                    DungeonEntryInfoOuterClass.DungeonEntryInfo.newBuilder().setDungeonId(recommended));
        }

        return builder.build();
    }

    /**
     * The floor of the domain to point the player at, or 0 when it cannot be worked out.
     *
     * <p>This used to be the constant 130 with a TODO against it - dungeon 130 is "Memories: Duel to
     * the Fiery Death IV", a boss arena in another scene, offered as the recommendation for every
     * domain in the book. The entry id is the id of the scene point the domain sits on, and that
     * point carries the domain's floors in ascending order, so the honest answer is the highest
     * floor this player is allowed into. A point with no floors behind it gets no recommendation
     * rather than a wrong one.
     */
    private int recommendedDungeon(DungeonEntryData data) {
        var point = GameData.getScenePointEntryById(data.getSceneId(), data.getDungeonEntryId());
        if (point == null || point.getPointData() == null) return 0;

        var dungeonIds = point.getPointData().getDungeonIds();
        if (dungeonIds == null || dungeonIds.length == 0) return 0;

        var level = this.player.getLevel();
        var best = 0;
        for (var dungeonId : dungeonIds) {
            var dungeon = GameData.getDungeonDataMap().get(dungeonId);
            if (dungeon == null) continue;
            if (dungeon.getLimitLevel() > level) continue;
            best = dungeonId;
        }

        // Below the entry level of every floor, name the first one so the book still has something
        // to show.
        return best != 0 ? best : dungeonIds[0];
    }
}
