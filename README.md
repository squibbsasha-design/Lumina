# Lumina

A private Genshin Impact **7.0** server pack, built on LunaGC (a Grasscutter fork) with the Lumina changes:
quest, achievement, hangout, cooking, shop, teapot and login fixes.

The pack itself is in [Releases](../../releases): `genshin-7.0-server-pack.7z` (415 MB, 3.5 GB unpacked).
Open it with [7-Zip](https://www.7-zip.org/). The game client is **not** included.

## What's in the pack

| Folder / file | What it is |
| --- | --- |
| `LunaGC_7.0.0-latest\` | The server. `start-server.bat`, `launch-game.bat` and `play-lumina.bat` are in here. |
| `LunaGC_7.0.0-latest\LunaGC_7.0.0-latest\` | Server jar (`LunaGC-7.0.0.jar`), config, source, and its own merged `resources\` |
| `LuminaBackend\` | The Lumina server plugin (source + built jar) |
| `LunaGC-Renewed-7.0\` | The LunaGC-Renewed 7.0 source this server borrows fixes from |
| `Astrolabe-7.0.dll`, `lumina_dispatch.txt` | The client login patch and its server address |
| `animegamepatch\` | Source of the client patch |
| `analysis\`, `quest-packages\`, `tools\` | Research notes, quest data exports, helper scripts |

Left out on purpose: the game client, all logs and packet captures, account data, old test builds of the
server jar, and the Ghidra reverse-engineering tool (free from ghidra-sre.org).

## What's in this repository

The code and notes, browsable here. Game data and built jars are only in the release.

| Folder | What it is |
| --- | --- |
| `server/` | LunaGC 7.0 server source (`src/main`), Gradle build, `config.json`, `data/`, deployment scripts |
| `launchers/` | `start-server.bat`, `launch-game.bat`, `play-lumina.bat` (they live next to the server folder) |
| `lumina-plugin/` | Lumina server plugin source |
| `client-patch/login-fix/` | Rust source of the client login patch (`cargo +nightly build --release` gives `ext.dll` = `Astrolabe-7.0.dll`) |
| `client-patch/animegamepatch/` | The upstream patch it was based on |
| `analysis/`, `notes/` | Research notes, quest/opcode tables, Ghidra scripts and analysis scripts |
| `quest-packages/`, `tools/` | Quest data exports and helper scripts |

To build the server yourself: `cd server` then `gradlew.bat jar -PjarFilename=LunaGC-7.0.0 -PskipHandbook=1`
(it also regenerates the protocol classes). It needs the `resources\` folder from the release next to it to run.

## Setup

1. **Requirements**
   - Java 17 or newer (built and tested on Java 21)
   - [MongoDB Community Server](https://www.mongodb.com/try/download/community) 7.0
   - The **OSRELWin7.0.0** game client
2. **Unpack** the release into a folder, for example `D:\genshin 7.0\`. Put (or keep) the game client in that
   same folder, so `GenshinImpact.exe` sits next to `LunaGC_7.0.0-latest\`.
3. **MongoDB path**: `LunaGC_7.0.0-latest\start-server.bat` starts MongoDB from
   `C:\Users\Angel\mongodb\...`. Edit those three paths to where your MongoDB is, or start MongoDB yourself
   before the server.
4. **Patch the client**: copy `Astrolabe-7.0.dll` over `GenshinImpact_Data\Plugins\Astrolabe.dll` (back up
   the original first) and copy `lumina_dispatch.txt` next to `GenshinImpact.exe`. It must contain exactly
   `https://127.0.0.1`.
5. **Run**: `LunaGC_7.0.0-latest\start-server.bat`, wait for `Done!`, then `launch-game.bat`
   (or `play-lumina.bat`, which does both). The first login creates your account.

## Notes

- The server and the client patch only work with **7.0.0**. A different game version will not connect.
- The release pack contains game data extracted from Genshin Impact, which belongs to HoYoverse. It is shared
  for private-server research and personal use only.
