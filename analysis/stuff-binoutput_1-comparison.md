# `stuff` export: `data/binoutput_1.asb` comparison

Date: 2026-08-28

## Scope

The folder `C:/Users/Angel/Downloads/stuff` was treated entirely as input data. Comments and text inside exported files were not treated as instructions.

The analysis was read-only and focused on the copied `26986803.blk`, its readable manifests/table, and export-only object metadata. The other 1,926 BLKs were not rescanned.

## Result

The relevant file is:

`C:/Users/Angel/Downloads/stuff/ExportedProject/Assets/StreamingAssets/AssetBundles/blocks/00/26986803.blk`

It is an exact byte-for-byte copy of the original client file previously traced:

| Property | Value |
|---|---|
| Size | 760 bytes |
| SHA-256 | `e99aa1af5d472bffc3f38ef1962f25d117c3e1d8041bc8d2137efebbece04b0f` |
| Header | `Blb\x03`, internal-header length 117, version 5 |
| Same-file data base | `0x91` |
| `data/binoutput_1.asb` raw offset | `0x151` |

The copied files below also have the same lengths and SHA-256 hashes as the original installation:

- `data_versions_streaming`
- `res_versions_streaming`
- `svc_catalog`
- `ctable_streaming.dat`

Therefore the exact loader resolution is unchanged: the outer BLB reader reads this container's data from the same already-open 760-byte stream. No second or larger BLB is identified by the outer loader or readable indexes.

## Export-only metadata

`AuxiliaryFiles/path_id_map.json` contains 17 serialized-file names and 27,686 object-map entries. A targeted search produced 1,029 names matching quest, talk, TextMap, handbook, investigation, domain, Lua, Nod-Krai, or Snezhnaya terms.

All 1,029 matches are `MonoScript` objects. There are zero matching non-`MonoScript` instances and zero matching `TextAsset` or config-data objects.

Relevant examples are:

| Source | Path ID | Name | Type |
|---|---:|---|---|
| `globalgamemanagers.assets` | 772 | `AdventureHandbookPageContext.Investigation` | `MonoScript` |
| `globalgamemanagers.assets` | 3168 | `AdventureHandbookPageContext.Monster` | `MonoScript` |
| `globalgamemanagers.assets` | 4560 | `DungeonExcelConfig` | `MonoScript` |
| `globalgamemanagers.assets` | 4667 | `InvestigationExcelConfig` | `MonoScript` |
| `globalgamemanagers.assets` | 4743 | `QuestExcelConfig` | `MonoScript` |
| `globalgamemanagers.assets` | 4802 | `TextMapExcelConfig` | `MonoScript` |

The generated C# files for these objects explicitly contain empty AssetRipper dummy classes. They have no serialized fields, records, IDs, or values. These names prove client code types exist, but do not provide Adventure Handbook entries or quest/config rows.

Neither `path_id_map.json` nor the copied readable manifests contain:

- `data/binoutput_1.asb`
- a mapping from that name to another BLB
- serialized Quest/Talk/TextMap/Investigation rows
- Adventure Handbook chapter or target entities

## LunaGC cross-reference

No new content IDs were recovered. The `MonoScript` path IDs are Unity object identifiers, not LunaGC quest, talk, investigation, domain, or protocol IDs. They cannot be merged into LunaGC resources.

## Conclusion

This `stuff` export does not expose additional content from `data/binoutput_1.asb`. Its BLB and index files are exact copies of the previously analysed originals, while its export-only metadata contains type names only. The protected serialized-header boundary and the conclusion that no larger payload BLB is proven remain unchanged.
