# LunaGC server patch

Quest `360` references `QUEST_EXEC_SET_IS_WEATHER_LOCKED`. The inspected LunaGC
7.0 source declared that action but did not implement its handler. A handler was
added to the working server at:

`src/main/java/emu/grasscutter/game/quest/exec/ExecSetWeatherLocked.java`

It reads the first action parameter (`1` means locked, other values mean
unlocked) and updates `PROP_IS_WEATHER_LOCKED` on the quest owner. The `missing`
marker was also removed from the matching `QuestExec` enum entry.

The complete LunaGC source passed:

`gradlew.bat compileJava --no-daemon`

A runnable, separately named server build was also produced beside the existing
server JAR:

`LunaGC-7.0.0-questpatched.jar`

Its manifest points to `emu.grasscutter.Grasscutter`, and the archive was checked
to contain `ExecSetWeatherLocked.class`. It does not replace the existing
`LunaGC-7.0.0.jar`; choose the patched filename when launching the server.

The portable handler source is included in `server-patches/`. A different server
checkout needs both that file and the enum marker cleanup, followed by a normal
server rebuild. The data bundles themselves do not need to overwrite LunaGC's
resource files: the six source quest definitions were already present there.
