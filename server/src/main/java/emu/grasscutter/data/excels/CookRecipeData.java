package emu.grasscutter.data.excels;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import emu.grasscutter.data.ResourceType.LoadPriority;
import emu.grasscutter.data.common.ItemParamData;
import java.util.List;
import lombok.Getter;

@ResourceType(
        name = {"CookRecipeExcelConfigData.json"},
        loadPriority = LoadPriority.LOW)
@Getter
public class CookRecipeData extends GameResource {
    @Getter(onMethod_ = @Override)
    private int id;

    private int rankLevel;
    private boolean isDefaultUnlocked;
    private int maxProficiency;

    /**
     * The 7.0 dump carries these two under each other's names.
     *
     * <p>The JSON "qualityOutputVec" is the list of raw materials the recipe consumes - Fowl and
     * Sweet Flower for Sweet Madame - while "inputVec" is what the recipe produces, one entry per
     * quality tier: suspicious, normal, delicious. Taken at face value the server charged the
     * player the finished dish and paid out the ingredients, so cooking could never succeed.
     *
     * <p>Bound to correctly named fields here so no caller has to remember the swap.
     */
    @SerializedName("qualityOutputVec")
    private List<ItemParamData> ingredients;

    @SerializedName("inputVec")
    private List<ItemParamData> qualityOutputs;
}
