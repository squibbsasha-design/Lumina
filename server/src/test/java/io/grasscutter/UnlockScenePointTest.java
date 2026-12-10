package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.scripts.ScriptLib;
import java.lang.reflect.Method;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Guards ScriptLib.UnlockScenePoint against the failure that motivated it.
 *
 * <p>Scene scripts call {@code ScriptLib.UnlockScenePoint(context, pointId)}. The method did not
 * exist, so Lua resolved it to nil and the trigger died at the call:
 *
 * <pre>
 * scene3_group133001112.lua:124  attempt to call nil
 *   in action_EVENT_ANY_MONSTER_DIE_216
 * </pre>
 *
 * <p>Everything after that call in the handler was skipped, so the point stayed locked.
 *
 * <p>What this test can and cannot do: invoking the method for real needs a live Scene, World and
 * Player, which the test harness has no fixture for. What it does pin is the part that actually
 * broke - that a method of exactly this name and shape is present on ScriptLib and reachable by
 * the Lua binding, which resolves members reflectively. If someone renames it, changes its arity,
 * or changes its return type away from the int convention the scripts test with {@code 0 ~= ...},
 * the callers silently go back to calling nil.
 */
public class UnlockScenePointTest {

    @Test
    @DisplayName("UnlockScenePoint exists with the arity and return type Lua expects")
    public void methodIsExposedToLua() throws Exception {
        Method m = ScriptLib.class.getMethod("UnlockScenePoint", int.class);

        assertEquals(
                int.class,
                m.getReturnType(),
                "scripts branch on `0 ~= ScriptLib.UnlockScenePoint(...)`, so it must return int");
        assertEquals(
                1,
                m.getParameterCount(),
                "Lua passes (context, pointId); the binding drops context, leaving one int");
        assertTrue(
                java.lang.reflect.Modifier.isPublic(m.getModifiers()),
                "the Lua binding only resolves public members");
    }

    @Test
    @DisplayName("Invalid point ids are rejected with a failure code, not an exception")
    public void nonPositivePointIdReturnsFailure() throws Exception {
        // A bare instance is enough for the parameter guard: it returns before touching the scene.
        // This is the contract that keeps a bad script argument from throwing out of the Lua bridge
        // and aborting the whole trigger, which is how the group-variable bug used to behave.
        ScriptLib lib = new ScriptLib();
        Method m = ScriptLib.class.getMethod("UnlockScenePoint", int.class);

        assertEquals(1, m.invoke(lib, 0), "point id 0 must return the parameter failure code");
        assertEquals(1, m.invoke(lib, -5), "a negative point id must return the parameter failure code");
    }
}
