package emu.grasscutter.game.props;

import emu.grasscutter.scripts.constants.IntValueEnum;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import java.util.stream.Stream;


public enum ElementType implements IntValueEnum {
    None(0, FightProperty.FIGHT_PROP_CUR_WIND_ENERGY, FightProperty.FIGHT_PROP_MAX_WIND_ENERGY),
    Fire(
            1,
            FightProperty.FIGHT_PROP_CUR_FIRE_ENERGY,
            FightProperty.FIGHT_PROP_MAX_FIRE_ENERGY,
            10101,
            "TeamResonance_Fire_Lv2",
            1),
    Water(
            2,
            FightProperty.FIGHT_PROP_CUR_WATER_ENERGY,
            FightProperty.FIGHT_PROP_MAX_WATER_ENERGY,
            10201,
            "TeamResonance_Water_Lv2",
            2),
    Grass(
            3,
            FightProperty.FIGHT_PROP_CUR_GRASS_ENERGY,
            FightProperty.FIGHT_PROP_MAX_GRASS_ENERGY,
            10501,
            "TeamResonance_Grass_Lv2",
            7),
    Electric(
            4,
            FightProperty.FIGHT_PROP_CUR_ELEC_ENERGY,
            FightProperty.FIGHT_PROP_MAX_ELEC_ENERGY,
            10401,
            "TeamResonance_Electric_Lv2",
            6),
    Ice(
            5,
            FightProperty.FIGHT_PROP_CUR_ICE_ENERGY,
            FightProperty.FIGHT_PROP_MAX_ICE_ENERGY,
            10601,
            "TeamResonance_Ice_Lv2",
            4),
    Frozen(6, FightProperty.FIGHT_PROP_CUR_ICE_ENERGY, FightProperty.FIGHT_PROP_MAX_ICE_ENERGY),
    Wind(
            7,
            FightProperty.FIGHT_PROP_CUR_WIND_ENERGY,
            FightProperty.FIGHT_PROP_MAX_WIND_ENERGY,
            10301,
            "TeamResonance_Wind_Lv2",
            3),
    Rock(
            8,
            FightProperty.FIGHT_PROP_CUR_ROCK_ENERGY,
            FightProperty.FIGHT_PROP_MAX_ROCK_ENERGY,
            10701,
            "TeamResonance_Rock_Lv2",
            5),
    AntiFire(9, FightProperty.FIGHT_PROP_CUR_FIRE_ENERGY, FightProperty.FIGHT_PROP_MAX_FIRE_ENERGY),
    Default(
            255,
            FightProperty.FIGHT_PROP_CUR_FIRE_ENERGY,
            FightProperty.FIGHT_PROP_MAX_FIRE_ENERGY,
            10801,
            "TeamResonance_AllDifferent"),
    // Game-name aliases for old server data compatibility.
    // These MUST carry the same depotIndex as the constant they alias. The three-argument
    // constructor leaves it at 0, and index 0 is the element-less Traveler depot - so an alias
    // reaching Avatar.changeElement() strips the Traveler's skill and burst instead of granting
    // them. The teamResonance fields stay empty on purpose: the value map below resolves to the
    // primary constants, so only the depot index has to be right here.
    Anemo(7, FightProperty.FIGHT_PROP_CUR_WIND_ENERGY, FightProperty.FIGHT_PROP_MAX_WIND_ENERGY, 0, null, 3),
    Geo(8, FightProperty.FIGHT_PROP_CUR_ROCK_ENERGY, FightProperty.FIGHT_PROP_MAX_ROCK_ENERGY, 0, null, 5),
    Pyro(1, FightProperty.FIGHT_PROP_CUR_FIRE_ENERGY, FightProperty.FIGHT_PROP_MAX_FIRE_ENERGY, 0, null, 1),
    Hydro(2, FightProperty.FIGHT_PROP_CUR_WATER_ENERGY, FightProperty.FIGHT_PROP_MAX_WATER_ENERGY, 0, null, 2),
    Cryo(5, FightProperty.FIGHT_PROP_CUR_ICE_ENERGY, FightProperty.FIGHT_PROP_MAX_ICE_ENERGY, 0, null, 4),
    Electro(4, FightProperty.FIGHT_PROP_CUR_ELEC_ENERGY, FightProperty.FIGHT_PROP_MAX_ELEC_ENERGY, 0, null, 6),
    Dendro(3, FightProperty.FIGHT_PROP_CUR_GRASS_ENERGY, FightProperty.FIGHT_PROP_MAX_GRASS_ENERGY, 0, null, 7);

    private static final Int2ObjectMap<ElementType> map = new Int2ObjectOpenHashMap<>();
    private static final Map<String, ElementType> stringMap = new HashMap<>();

    static {
        // Create bindings for each value.
        Stream.of(ElementType.values())
                .forEach(
                        entry -> {
                            // putIfAbsent, not put: the game-name aliases at the end of the enum
                            // share their values with the primary constants, and a plain put let
                            // them overwrite the primaries - so getTypeByValue(7) answered Anemo
                            // rather than Wind, losing the team resonance data with it. Declaration
                            // order puts the primaries first, so first-write-wins is what we want.
                            map.putIfAbsent(entry.getValue(), entry);
                            stringMap.put(entry.name(), entry);
                        });
    }

    private final int value;
    private final int teamResonanceId;
    private final FightProperty curEnergyProp;
    private final FightProperty maxEnergyProp;
    private final int depotIndex;
    private final int configHash;

    ElementType(int value, FightProperty curEnergyProp, FightProperty maxEnergyProp) {
        this(value, curEnergyProp, maxEnergyProp, 0, null, 0);
    }

    ElementType(
            int value,
            FightProperty curEnergyProp,
            FightProperty maxEnergyProp,
            int teamResonanceId,
            String configName) {
        this(value, curEnergyProp, maxEnergyProp, teamResonanceId, configName, 1);
    }

    ElementType(
            int value,
            FightProperty curEnergyProp,
            FightProperty maxEnergyProp,
            int teamResonanceId,
            String configName,
            int depotIndex) {
        this.value = value;
        this.curEnergyProp = curEnergyProp;
        this.maxEnergyProp = maxEnergyProp;
        this.teamResonanceId = teamResonanceId;
        this.depotIndex = depotIndex;
        if (configName != null) {
            this.configHash = Utils.abilityHash(configName);
        } else {
            this.configHash = 0;
        }
    }


    public int getValue() { return value; }
    public int getTeamResonanceId() { return teamResonanceId; }
    public FightProperty getCurEnergyProp() { return curEnergyProp; }
    public FightProperty getMaxEnergyProp() { return maxEnergyProp; }
    public int getDepotIndex() { return depotIndex; }
    public int getConfigHash() { return configHash; }
    public static ElementType getTypeByValue(int value) {
        return map.getOrDefault(value, None);
    }

    public static ElementType getTypeByName(String name) {
        return stringMap.getOrDefault(name, None);
    }
}
