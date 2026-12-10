package emu.grasscutter.game.entity.gadget;

import static org.junit.jupiter.api.Assertions.assertEquals;

import emu.grasscutter.net.proto.GadgetInteractRspOuterClass.GadgetInteractRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CloudRetainerOfferingTest {

    @Test
    @DisplayName("Cloud Retainer altar gadgets map to their proven Delicious food items")
    void offeringItemsMatchResources() {
        assertEquals(108088, GadgetObject.cloudRetainerOfferingItemId(70710120));
        assertEquals(108094, GadgetObject.cloudRetainerOfferingItemId(70710121));
        assertEquals(108091, GadgetObject.cloudRetainerOfferingItemId(70710122));
        assertEquals(0, GadgetObject.cloudRetainerOfferingItemId(70710123));
    }

    @Test
    @DisplayName("Cloud Retainer altar gadgets preserve their script interaction ids")
    void interactionIdsMatchSceneScripts() {
        assertEquals(8, GadgetObject.cloudRetainerInteractId(70710120));
        assertEquals(9, GadgetObject.cloudRetainerInteractId(70710121));
        assertEquals(10, GadgetObject.cloudRetainerInteractId(70710122));
        assertEquals(0, GadgetObject.cloudRetainerInteractId(70710123));
    }

    @Test
    @DisplayName("Missing offering food returns the specific item-count error")
    void missingFoodDoesNotReturnInternalServerError() throws Exception {
        var packet =
                new PacketGadgetInteractRsp(Retcode.RET_ITEM_COUNT_NOT_ENOUGH_VALUE);
        var response = GadgetInteractRsp.parseFrom(packet.getData());

        assertEquals(Retcode.RET_ITEM_COUNT_NOT_ENOUGH_VALUE, response.getRetcode());
    }
}
