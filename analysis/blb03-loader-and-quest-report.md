# Genshin 7.0 BLB3 loader and quest-resource report

Date: 2026-08-28

## Safety and scope

- The original client files were opened read-only.
- GenshinStudio was tested against copies of `20527480.blk` and `blocks/00/26986803.blk`.
- SHA-256 hashes of each copy match its original.
- No client file was modified.
- No key was searched for, extracted, or inferred.
- No protected container was bypassed.

## GenshinStudio fork result

The existing `AssetStudio` core built successfully for `net6.0` with zero warnings and zero errors.

Both copied 7.0 BLB files produced the same native result:

- `FileReader.FileType`: `ResourceFile`
- direct `new BlkFile(reader)`: `not a blk`

This matches the fork's source:

- file detection recognizes the null-terminated signature `blk` (`62 6c 6b 00`)
- `BlkFile` requires integer magic `0x006b6c62`
- the 7.0 files begin `42 6c 62 03` (`Blb\x03`)

Therefore this fork does not natively support the exact 7.0 container version. It cannot build a BLK/CAB map or perform a normal export from these files. The parser was not patched.

## Readable manifest mapping

| Manifest | Total rows | BLB rows | Quest-named rows |
|---|---:|---:|---:|
| `pkg_version` | 2,672 | 1,927 | 51 |
| `res_versions_streaming` | 2,487 | 1,388 | 51 |
| `data_versions_streaming` | 533 | 533 | 0 |

The 1,388 resource BLBs and 533 design-data BLBs are disjoint and together equal 1,921 block-container rows in `pkg_version`. The other six are four tiny `AssetBundles/blocks/00` files, one `VideoAssets` BLB, and the root `StreamingAssets/20527480.blk`.

All 51 readable quest-named entries are loose video files, not QuestExcel/Talk/Lua data:

- 31 Nod-Krai Archon Quest cutscenes
- 7 Nod-Krai character/legend cutscenes
- 4 Nod-Krai World Quest cutscenes
- 9 `Cs_ZD_AQ70...` Snezhnaya placeholders

`svc_catalog` adds shader-only evidence for Snezhnaya `WQ77100` and Nod-Krai scene/effect assets. It does not identify a BLB container or provide quest rows.

The readable manifests identify which files are resource versus design-data containers, but do not map a logical asset path to a specific BLB. No local `asset_index` JSON is present. `ctable_streaming.dat` is 28,160,000 bytes and exposes no readable quest/resource paths; no schema is claimed for it.

## Ghidra loader-flow evidence

The separate Ghidra project imported the 431 MB executable with automatic analysis disabled, then disassembled only confirmed loader sites.

Four exact `Blb\x03` comparisons exist in executable code:

- `0x14151aa02`
- `0x14151aa49`
- `0x14151b553`
- `0x14151b58e`

The validator at `0x14151aa00` establishes:

1. bytes 0-3 must equal `Blb\x03`
2. the byte at offset 8 must be version 4 or 5
3. the unsigned 32-bit field at offset 4 must be at least `0x48`

The stream loader at `0x14151b360` establishes:

1. it opens a generic resource stream
2. it reads exactly 12 bytes for the initial header
3. it validates the same magic, version, and minimum offset-4 size
4. it reads the offset-4 size plus an additional 16 bytes for version 5
5. for version 5, the internal parsed-data pointer advances by 16 bytes
6. it builds internal block and directory/index tables from the parsed header

Direct-call tracing establishes that the parser is shared infrastructure rather than a quest-specific loader:

- `0x14151b200` calls the stream loader from two branches and acts as its immediate open wrapper.
- Other direct callers occur at `0x14151d7d0`, `0x1415239d0`, and `0x141959470`.
- `0x141959bf0` calls the open wrapper; its surrounding flow performs chunk reads and an integrity check before marking the load complete.
- The `StreamingAssets` root helper has direct callers at `0x140a4fae0`, `0x1413df4e0`, `0x1415964c0`, and `0x141610cf0`.

The executable is stripped, and none of these callers has a readable Quest, Talk, TextMap, Lua, or scene/group identity. They are therefore reported only as generic resource-loading consumers; assigning a quest subsystem name would be speculation.

The function at `0x1417a8aa0` constructs/joins the readable `StreamingAssets` base path.

The literal names `ctable_streaming.dat`, `res_versions_streaming`, `data_versions_streaming`, and `svc_catalog` do not occur in the executable as ASCII or UTF-16LE. The only `.blk` literal found is part of the unrelated string `tex.blk`, so it is not evidence of the container filename builder.

This proves the generic BLB3 loader flow. It does **not** establish a readable global resource-ID-to-BLB map. No Quest, MainQuest, Talk, TextMap, or Lua consumer was connected to these loader sites.

## Quest-content consequence

### Nod-Krai

The useful playable data still comes from the readable `animegamedata2-main` dataset, not the client BLBs. LunaGC already received the 31 records that passed the no-stall validation plus the available chapter/title metadata. The remaining available bodies lack enough authoritative acceptance/start/dependency data to merge safely; in particular, the source omits `acceptCond` and `beginExec` rather than merely renaming those fields.

### Snezhnaya

The client and manifests prove that Snezhnaya content is referenced, including AQ7008, AQ7009, AQ7013/AQ7014, and WQ77100. They still do not provide the missing playable definitions. The staged MainQuest metadata has no matching `QuestExcelConfigData`, `BinOutput/Quest`, Talk, or Quest/Scene Lua bodies.

## Final determination

- **Found and usable:** native BLB3 header/loader semantics; container membership split; loose Nod-Krai/Snezhnaya cutscene identifiers; existing readable Nod-Krai quest bodies.
- **Referenced but not playable data:** Snezhnaya AQ/WQ cutscenes and shader assets.
- **Not found:** a readable asset-to-BLB index, additional quest rows inside normally accessible client data, or a complete Snezhnaya 7.0 quest dataset.

No new LunaGC resource rows were merged during this analysis.

## Targeted small-container pass

A later pass inspected only the 24 BLB3 files smaller than 100 KB. This avoided
rescanning the 53 GB block collection and produced exact logical-resource leads:

- `AssetBundles/blocks/00/26986803.blk` contains the literal
  `data/binoutput_1.asb` at file offset 337. This is the highest-priority target
  for configuration data, including possible quest and Adventure Handbook rows.
- `AssetBundles/blocks/04/32044910.blk` contains the literal
  `data/en/textmapbin_en_embedded.asb` at offset 313.
- `AssetBundles/blocks/00/22551915.blk` contains `lua/init.asb` at offset 385.
- `AssetBundles/blocks/00/25060239.blk` contains `lua/hotfix_data.asb` at offset 329.
- `AssetBundles/blocks/00/33067900.blk` contains `lua/hotfix_code.asb` at offset 312.
- `AssetBundles/blocks/00/32070509.blk` contains `injectfix_at_begin.asb` at offset 437.

These are literal paths in the client files, not inferred names. They establish
which small containers are relevant, but do not expose their serialized rows.
The installed GenshinStudio parser still rejects the outer `Blb\x03` version-5
container before it can load the referenced ASB. No decryption, key recovery, or
protected-container bypass was attempted.
