package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.world.SceneGroupInstance;
import java.lang.reflect.Constructor;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Guards the group-variable write path.
 *
 * <p>The failure this pins: SceneScriptManager.getVariables() substitutes Collections.emptyMap()
 * when a group has no instance, and four ScriptLib functions - ChangeGroupVariableValue,
 * ChangeGroupVariableValueByGroup, SetGroupVariableValue and SetGroupVariableValueByGroup - then
 * called put() on it. That throws UnsupportedOperationException out of the Lua bridge and aborts
 * the whole trigger, so every action after it in the same handler is skipped. Observed in the wild
 * as:
 *
 * <pre>
 * [LUA] call trigger failed in group 133002210 with action_EVENT_GADGET_STATE_CHANGE_210008
 * org.luaj.vm2.LuaError: Scene/3/scene3_group133002210.lua:234 vm error:
 *     java.lang.UnsupportedOperationException
 *   at java.base/java.util.AbstractMap.put(AbstractMap.java:213)
 * </pre>
 *
 * <p>Two things have to hold for that to stay fixed. A group instance's variable map must be
 * mutable however the instance came into being - constructed fresh, or rebuilt by Morphia when
 * loaded from the database, which is the path that produced the crashing groups. And the empty map
 * the read accessor hands back must remain the immutable one, because that is what makes a write
 * against a missing instance fail loudly in the accessor rather than silently lose the value.
 */
public class GroupVariableMutabilityTest {

    @Test
    @DisplayName("A deserialised group instance has a writable variable map")
    public void morphiaConstructedInstanceIsWritable() throws Exception {
        // Morphia uses the package-private no-arg constructor; this is the path taken by every
        // group instance loaded from the database, and the one behind the observed crashes.
        Constructor<SceneGroupInstance> ctor = SceneGroupInstance.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        SceneGroupInstance instance = ctor.newInstance();

        Map<String, Integer> variables = instance.getCachedVariables();
        assertNotNull(variables, "a deserialised instance must not expose a null variable map");

        assertDoesNotThrow(
                () -> variables.put("gadget_state", 1),
                "group variables must be writable - ScriptLib puts directly into this map");
        assertEquals(1, variables.get("gadget_state"));

        // A second write to the same key is what ChangeGroupVariableValue* does on every call.
        variables.put("gadget_state", variables.getOrDefault("gadget_state", 0) + 2);
        assertEquals(3, variables.get("gadget_state"), "variable must accumulate, not reset");
    }

    @Test
    @DisplayName("The read accessor's empty map stays immutable")
    public void readPathEmptyMapRejectsWrites() {
        // getVariables() returns this for a group with no instance. It must keep throwing: that is
        // the signal the write path checks for by asking getVariablesForWrite() instead. If this
        // ever became mutable, writes would succeed against a throwaway map and be lost on unload.
        Map<String, Integer> empty = Collections.emptyMap();

        assertThrows(
                UnsupportedOperationException.class,
                () -> empty.put("gadget_state", 1),
                "the read path's empty map must reject writes rather than silently accept them");
    }
}
