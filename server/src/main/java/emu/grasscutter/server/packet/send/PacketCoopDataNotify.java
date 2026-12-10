package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.CoopPointData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.CoopChapterOuterClass;
import emu.grasscutter.net.proto.CoopDataNotifyOuterClass;
import emu.grasscutter.net.proto.CoopPointOuterClass;
import java.util.Comparator;

/**
 * The Hangout Event menu: every hangout, its points, and how far this player has got in each.
 *
 * <p>This used to carry nothing but each chapter's start point and no player state at all, so the
 * menu could only show a hangout as untouched - no branch reachable past the first, no endings seen,
 * and nothing to resume.
 */
public class PacketCoopDataNotify extends BasePacket {

    public PacketCoopDataNotify(Player player) {
        super(PacketOpcodes.CoopDataNotify);

        var proto = CoopDataNotifyOuterClass.CoopDataNotify.newBuilder();
        var manager = player == null ? null : player.getMainCoopManager();
        var running = manager == null ? null : manager.getRunningChapter();

        proto.setIsHaveProgress(running != null);
        if (running != null) proto.setCurCoopPoint(running.getCurPointId());

        if (player != null && player.getViewedCoopChapters() != null) {
            proto.addAllViewedChapterList(player.getViewedCoopChapters());
        }

        GameData.getCoopChapterDataMap()
                .values()
                .forEach(
                        chapterData -> {
                            var state = manager == null ? null : manager.getState(chapterData.getId());
                            var chapter =
                                    CoopChapterOuterClass.CoopChapter.newBuilder().setId(chapterData.getId());

                            // Every hangout is left open rather than checked against its unlock conditions:
                            // those name quests a save on this server may never have been handed.
                            chapter.setState(CoopChapterOuterClass.CoopChapter.State.STATE_ACCEPT);

                            var endings = 0;
                            var points =
                                    GameData.getCoopPointDataMap().values().stream()
                                            .filter(p -> p.getChapterId() == chapterData.getId())
                                            .sorted(Comparator.comparingInt(CoopPointData::getId))
                                            .toList();

                            for (var point : points) {
                                if ("POINT_END".equals(point.getType())) endings++;
                                chapter.addCoopPointList(
                                        manager == null
                                                ? CoopPointOuterClass.CoopPoint.newBuilder().setId(point.getId()).build()
                                                : manager.pointProto(point, state));
                            }

                            chapter.setTotalEndCount(endings);
                            if (state != null) {
                                chapter.setFinishedEndCount(state.getSeenEndings().size());
                                state.getSeenEndings().forEach(chapter::putSeenEndingMap);
                            }

                            proto.addChapterList(chapter);
                        });

        this.setData(proto);
    }
}
