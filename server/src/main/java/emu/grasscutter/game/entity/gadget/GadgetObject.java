package emu.grasscutter.game.entity.gadget;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;

public class GadgetObject extends GadgetContent {
    private int itemId;

    public GadgetObject(EntityGadget gadget) {
        super(gadget);
        GatherData gatherData = GameData.getGatherDataMap().get(gadget.getPointType());
        if (gatherData != null) {
            this.itemId = gatherData.getItemId();
        }
    }

    @Override
    public boolean onInteract(Player player, GadgetInteractReqOuterClass.GadgetInteractReq req) {
        var metaGadget = getGadget().getMetaGadget();
        var requiredItemId = cloudRetainerOfferingItemId(getGadget().getGadgetId());
        var expectedInteractId = cloudRetainerInteractId(getGadget().getGadgetId());

        // These three scripted altar gadgets are not gather nodes. Their interaction data and the
        // matching MaterialExcel rows identify the exact Delicious food consumed, while their Lua
        // groups all wait for Default -> GearStart before notifying quest 1009.
        if (requiredItemId != 0
                && metaGadget != null
                && metaGadget.interact_id == expectedInteractId) {
            var response =
                    new PacketGadgetInteractRsp(
                            getGadget(),
                            InteractTypeOuterClass.InteractType.InteractType_INTERACT_QUEST_GADGET,
                            req.getOpType());

            // A duplicate request can arrive before the quest executor unloads the suite. It must
            // not consume a second serving or fire the Lua trigger twice.
            if (getGadget().getState() == ScriptGadgetState.GearStart) {
                player.sendPacket(response);
                return false;
            }

            if (!player.getInventory().removeItem(requiredItemId, 1)) {
                player.sendPacket(
                        new PacketGadgetInteractRsp(
                                RetcodeOuterClass.Retcode.RET_ITEM_COUNT_NOT_ENOUGH_VALUE));
                return false;
            }

            Grasscutter.getLogger()
                    .info(
                            "Cloud Retainer offering: player {} used item {} on gadget {} (group {}, config {}).",
                            player.getUid(),
                            requiredItemId,
                            getGadget().getGadgetId(),
                            getGadget().getGroupId(),
                            getGadget().getConfigId());
            player.sendPacket(response);
            getGadget().updateState(ScriptGadgetState.GearStart);
            return false;
        }

        // This is a workaround until a proper gadget interaction system can be put in place.
        ItemData itemData = GameData.getItemDataMap().get(this.itemId);
        if (itemData == null) {
            // Not every plain gadget is a gather node - most have no item behind them at all. That is
            // a normal outcome, but the client is still waiting on an answer, and returning silently
            // here leaves its "press F" prompt hanging with nothing to release it. Answer, then stop.
            player.sendPacket(new PacketGadgetInteractRsp());
            return false;
        }

        GameItem item = new GameItem(itemData, 1);
        player.getInventory().addItem(item, ActionReason.Gather);

        var ScriptArgs =
                new ScriptArgs(getGadget().getGroupId(), EventType.EVENT_GATHER, getGadget().getConfigId());
        if (getGadget().getMetaGadget() != null) {
            ScriptArgs.setEventSource(getGadget().getMetaGadget().config_id);
        }
        getGadget().getScene().getScriptManager().callEvent(ScriptArgs);

        getGadget()
                .getScene()
                .broadcastPacket(
                        new PacketGadgetInteractRsp(
                                getGadget(), InteractTypeOuterClass.InteractType.InteractType_INTERACT_GATHER));
        return true;
    }

    @Override
    public void onBuildProto(SceneGadgetInfoOuterClass.SceneGadgetInfo.Builder gadgetInfo) {}

    static int cloudRetainerOfferingItemId(int gadgetId) {
        return switch (gadgetId) {
            case 70710120 -> 108088; // Delicious Jewelry Soup
            case 70710121 -> 108094; // Delicious Mora Meat
            case 70710122 -> 108091; // Delicious Matsutake Meat Rolls
            default -> 0;
        };
    }

    static int cloudRetainerInteractId(int gadgetId) {
        return switch (gadgetId) {
            case 70710120 -> 8;
            case 70710121 -> 9;
            case 70710122 -> 10;
            default -> 0;
        };
    }
}
