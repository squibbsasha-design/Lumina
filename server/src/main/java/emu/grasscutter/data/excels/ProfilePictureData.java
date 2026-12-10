package emu.grasscutter.data.excels;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

/**
 * One selectable profile picture.
 *
 * <p>The id is what the client sends when a picture is chosen, and it is not an avatar id - picture
 * 100 is Amber, whose avatar id is 10000021. `unlockParam` holds whatever the picture is unlocked
 * by: an avatar, a costume, an item or a quest.
 */
@ResourceType(name = "ProfilePictureExcelConfigData.json")
@Getter
public class ProfilePictureData extends GameResource {
    /** Avatar ids start here; every other kind of unlock parameter is below it. */
    private static final int AVATAR_ID_BASE = 10000000;

    @Getter(onMethod_ = @Override)
    private int id;

    private int unlockParam;

    /**
     * The character this picture shows, or 0 when it is not a character portrait.
     *
     * <p>Read off the value rather than the excel's unlock-type column, whose name is scrambled in
     * this dump and would change again in the next one. The ranges do not overlap: characters run
     * 10000002-10000132 here, while costumes, items and quests are all five or six digits.
     */
    public int getAvatarId() {
        return this.unlockParam >= AVATAR_ID_BASE ? this.unlockParam : 0;
    }

    /** The costume this picture shows, or 0. Costume ids sit in the 200000s. */
    public int getCostumeId() {
        return this.unlockParam < AVATAR_ID_BASE && this.unlockParam >= 200000 ? this.unlockParam : 0;
    }
}
