package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.excels.ProfilePictureData;
import java.io.FileReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pins the profile picture id spaces apart.
 *
 * <p>A picture id and an avatar id are different numbers for the same character - picture 100 is
 * Amber, whose avatar id is 10000021 - and handing one back in the field meant for the other is
 * what stopped profile pictures being applied at all.
 */
public class ProfilePictureDataTest {
    private static ProfilePictureData[] pictures;

    @BeforeAll
    static void load() throws Exception {
        var file = Path.of("resources", "ExcelBinOutput", "ProfilePictureExcelConfigData.json");
        Assumptions.assumeTrue(Files.exists(file));
        pictures = new Gson().fromJson(new FileReader(file.toFile()), ProfilePictureData[].class);
    }

    @Test
    @DisplayName("Character portraits resolve to an avatar, costume portraits to a costume")
    void idsResolve() {
        var amber = Arrays.stream(pictures).filter(p -> p.getId() == 100).findFirst().orElseThrow();
        assertEquals(10000021, amber.getAvatarId(), "picture 100 should be Amber's avatar");
        assertEquals(0, amber.getCostumeId(), "a character portrait has no costume");

        var outfit = Arrays.stream(pictures).filter(p -> p.getId() == 101).findFirst().orElseThrow();
        assertEquals(0, outfit.getAvatarId(), "a costume portrait has no avatar of its own");
        assertEquals(202101, outfit.getCostumeId(), "picture 101 should be Amber's outfit");
    }

    @Test
    @DisplayName("No picture claims to be both a character and a costume")
    void idSpacesDoNotOverlap() {
        for (var picture : pictures) {
            assertFalse(
                    picture.getAvatarId() != 0 && picture.getCostumeId() != 0,
                    "picture " + picture.getId() + " resolved as both a character and a costume");
        }
    }

    @Test
    @DisplayName("Every picture id differs from the avatar id it depicts")
    void pictureIdIsNotAnAvatarId() {
        for (var picture : pictures) {
            if (picture.getAvatarId() == 0) continue;
            assertNotEquals(
                    picture.getId(),
                    picture.getAvatarId(),
                    "picture id and avatar id must not be interchangeable");
        }
    }
}
