package emu.grasscutter.server.packet.recv;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;
import java.util.HashSet;

/**
 * Remembers that the player has looked at a Hangout Event.
 *
 * <p>The client sends this when a hangout is opened in the Story Quest menu, carrying its chapter id,
 * and expects to get the list back in {@code CoopDataNotify.viewed_chapter_list} - that is what keeps
 * the unread mark off a hangout the player has already seen. It is the only hangout request the 7.0
 * dump has no name for, so the one field is read straight off the wire.
 *
 * <p>Playing a hangout is a different request ({@link PacketOpcodes#StartCoopPointReq}), so nothing
 * here starts a quest.
 */
@Opcodes(PacketOpcodes._SetCoopChapterViewedReq)
public final class HandlerSetCoopChapterViewedReq extends PacketHandler {
    /** The chapter id sits in field 15. */
    private static final int CHAPTER_FIELD = 15;

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var player = session.getPlayer();
        if (player == null) return;

        var chapterId = readChapterId(payload);
        if (chapterId <= 0) return;

        if (player.getViewedCoopChapters() == null) {
            player.setViewedCoopChapters(new HashSet<>());
        }

        if (player.getViewedCoopChapters().add(chapterId)) {
            player.save();
            Grasscutter.getLogger()
                    .debug("[Hangout] {} viewed chapter {}.", player.getNickname(), chapterId);
        }
    }

    private static int readChapterId(byte[] payload) throws Exception {
        var field = UnknownFieldSet.parseFrom(payload).asMap().get(CHAPTER_FIELD);
        if (field == null || field.getVarintList().isEmpty()) return 0;

        return field.getVarintList().get(0).intValue();
    }
}
