package emu.grasscutter.game.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import emu.grasscutter.net.proto.SceneGadgetInfoOuterClass.SceneGadgetInfo;
import emu.grasscutter.scripts.data.SceneGadget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EntityGadgetScriptMetadataTest {

    @Test
    @DisplayName("Script gadget interaction id is serialized to SceneGadgetInfo")
    void scriptInteractionIdIsSerialized() {
        var meta = new SceneGadget();
        meta.draft_id = 42;
        meta.interact_id = 9;
        var builder = SceneGadgetInfo.newBuilder();

        EntityGadget.applyScriptMetadata(builder, meta);

        var proto = builder.build();
        assertEquals(42, proto.getDraftId());
        assertEquals(9, proto.getInteractId());
    }
}
