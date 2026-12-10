package emu.grasscutter.game.expedition;

import dev.morphia.annotations.Entity;
import emu.grasscutter.net.proto.AvatarExpeditionInfoOuterClass.AvatarExpeditionInfo;
import lombok.*;

@Entity
@Getter
@Setter
public class ExpeditionInfo {
    private int state;
    private int expId;
    private int hourTime;
    private int startTime;

    /**
     * The character that was sent out.
     *
     * <p>The map holding these is keyed by avatar guid, and a guid is handed out fresh on every
     * login from a counter shared with the inventory - the same character comes back with a
     * different number, and the number it had may now belong to something else entirely. The guid
     * is how the client names a character, so it still has to be the key on the wire, but the
     * character has to be remembered by something that survives the session. Zero on records
     * written before this field existed.
     */
    private int avatarId;

    public AvatarExpeditionInfo toProto() {
        return AvatarExpeditionInfo.newBuilder()
                .setStateValue(this.getState())
                .setExpId(this.getExpId())
                .setHourTime(this.getHourTime())
                .setStartTime(this.getStartTime())
                .build();
    }
}
