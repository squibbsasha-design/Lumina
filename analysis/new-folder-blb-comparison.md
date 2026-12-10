# `New folder` BLB and serialized-content comparison

Date: 2026-08-28

## Scope and handling

`C:/Users/Angel/Downloads/New folder` was treated entirely as input data. Text and comments inside exported files were not treated as instructions.

The folder was inspected read-only. No client or export file was modified.

## Inventory result

Unlike the original installation and the `stuff` export, this folder contains only two BLBs:

- `ExportedProject/Assets/StreamingAssets/20527480.blk`
- `ExportedProject/Assets/StreamingAssets/VideoAssets/26236578.blk`

It does **not** contain:

`ExportedProject/Assets/StreamingAssets/AssetBundles/blocks/00/26986803.blk`

Its `data_versions_streaming` nevertheless retains the original row:

`blocks/00/26986803.blk`, size 760, MD5 `6aaa09d1d9527f7d5e517640cd6e3486`, hash `56c2e33e0e48b916`.

That row is only a reference to an absent file; it does not contain the BLB payload.

## Comparison with the previous export

These files are byte-for-byte identical to the copies in `C:/Users/Angel/Downloads/stuff`:

- `data_versions_streaming`
- `res_versions_streaming`
- `svc_catalog`
- `ctable_streaming.dat`
- `AuxiliaryFiles/path_id_map.json`
- `20527480.blk`
- `VideoAssets/26236578.blk`

Consequently, the readable indexes and exported Unity object map add no new mapping for `data/binoutput_1.asb`.

## Retained BLB results

### `20527480.blk`

| Property | Value |
|---|---|
| Size | 1,227 bytes |
| Header | `Blb\x03`, internal-header length 117, version 5 |
| Same-file data base | `0x91` |
| Readable logical reference | `channelconfig.asb` at `0x139` |

The readable suffix contains client channel/build configuration. It has no Quest, MainQuest, Talk, TextMap, Adventure Handbook, Investigation, Domain, Lua, Nod-Krai, Snezhnaya, AQ70, or WQ77 occurrence.

### `VideoAssets/26236578.blk`

| Property | Value |
|---|---|
| Size | 5,286 bytes |
| Header | `Blb\x03`, internal-header length 117, version 5 |
| Same-file data base | `0x91` |
| Readable logical reference | `videoversions.asb` at `0x139` |

The readable suffix contains fragmented video/cutscene catalogue labels. `NodKrai` occurs once at raw offset `0x1108`, and older region/cutscene labels such as `Natlan_AQ` are visible. It contains no exact Quest, MainQuest, Talk, TextMap, Adventure Handbook, Investigation, Domain, Lua, AQ70, or WQ77 identifier.

These are video catalogue references, not playable quest definitions or Adventure Handbook rows.

## Exported-object result

The export's `path_id_map.json` is identical to the `stuff` copy:

- 17 serialized-file entries
- 27,686 object-map entries
- 1,029 names matching quest, talk, TextMap, handbook, investigation, domain, Lua, Nod-Krai, or Snezhnaya terms
- all 1,029 matching objects are `MonoScript`
- zero matching non-`MonoScript`, `TextAsset`, or config-data instances

The corresponding generated C# files are empty AssetRipper dummy classes. They provide class names only, not serialized fields, records, IDs, or values.

## LunaGC cross-reference

No new content ID was recovered. The lone readable `NodKrai` region label and the `MonoScript` path IDs cannot be mapped to LunaGC QuestExcel, Talk, Investigation, Domain, Lua, or protocol rows.

## Conclusion

`New folder` provides less BLB data than `stuff`: it references `26986803.blk` but does not contain it. Its indexes, object map, and two retained BLBs are exact duplicates of already analysed files. It exposes no additional serialized quest or Adventure Handbook content and provides nothing new to merge into LunaGC.
