# `data/binoutput_1.asb` BLB resolution trace

Date: 2026-08-28

## Scope and safety

This trace used the original client files read-only. It was limited to:

- `GenshinImpact_Data/StreamingAssets/AssetBundles/blocks/00/26986803.blk`
- `pkg_version`
- `data_versions_streaming`
- `res_versions_streaming`
- `svc_catalog`
- exact-value probes in `ctable_streaming.dat`
- the only manifest-adjacent large design-data BLB, checked solely for exact reciprocal references
- the confirmed BLB loader functions in `GenshinImpact.exe`

No client file was modified. No protected key was searched for or extracted, and no protected transform was bypassed.

## Physical file and readable manifest identity

| Property | Proven value |
|---|---|
| Physical path | `GenshinImpact_Data/StreamingAssets/AssetBundles/blocks/00/26986803.blk` |
| File size | 760 bytes (`0x2f8`) |
| Block filename/identifier | `26986803` in bucket `00` |
| MD5 | `6aaa09d1d9527f7d5e517640cd6e3486` |
| Manifest hash | `56c2e33e0e48b916` |
| `pkg_version` row | line 1496 |
| `data_versions_streaming` row | line 2 |

`res_versions_streaming` and `svc_catalog` contain no row for this file and no occurrence of the logical ASB name.

## Proven `Blb\x03` version-5 header

The executable validator at `0x14151aa00` and stream loader at `0x14151b360` establish the following layout.

| File range | Target value | Loader-established role |
|---|---:|---|
| `0x00..0x03` | `42 6c 62 03` | Required `Blb\x03` magic (`0x03626c42` as little-endian integer) |
| `0x04..0x07` | `75 00 00 00` = 117 | Internal-header byte count; validator requires at least `0x48` |
| `0x08` | `05` | Version byte; loader accepts 4 or 5 |
| `0x09..0x0b` | `00 00 00` | Zero in this file; no independent meaning was established |
| `0x0c..0x1b` | 16 opaque bytes | Version-5 prefix passed to the loader's transform routine |
| `0x1c..0x90` | 117 bytes | Internal header consumed only after the version-5 transform |
| `0x91..0x2f7` | 615 bytes | Same-file block/data region |

For version 5, the loader computes the physical data base as:

`sourceStart + 12 + 16 + headerSize = 0 + 12 + 16 + 117 = 145 (0x91)`

The loader calls `FUN_140883470` on the internal header before reading its fields. The routine in turn dispatches to `FUN_1408829d0`. This report does not assign an encryption or compression label to that operation because the available evidence only proves that it is a required transform.

After that transform, `FUN_14151b360` treats the internal header as containing:

- block count at internal offset `0x18`
- directory/logical-entry count at `0x1c`
- relative block-offset table pointer at `0x20`
- relative directory-entry table pointer at `0x28`
- relative entry-flag bitset pointer at `0x30`
- block method/flags byte at `0x14`
- block-size shift byte at `0x15`

Those field roles are established by their runtime consumers. Their values for this file cannot be read faithfully without performing the protected transform, so no values are guessed here.

## Exact payload-read chain

The executable establishes this resolution chain:

1. `FUN_14151b200` creates a stream for the supplied physical source and calls `FUN_14151b360`.
2. `FUN_14151b360` validates `Blb\x03`, reads the fixed and internal headers, builds block and logical-entry tables, and stores data base `0x91` for this file.
3. Logical reads enter `FUN_14151bcb0`.
4. Its direct-read branch calls the already-open stream at `dataBase + requestedOffset`.
5. Its block branch reaches `FUN_14151c150` -> `FUN_14151c620` -> `FUN_14151cb60` -> `FUN_14151c430`.
6. `FUN_14151c430` also reads from the same already-open stream at `dataBase + cumulativeBlockOffset`.
7. For a version-5 block, `FUN_14151cb60` applies the same transform to at most the first `0x80` bytes of the fetched block before any method-specific processing.

No function in this chain opens another path, switches to another BLB, or consumes an external physical block identifier. At the outer BLB layer, the data is stored in `26986803.blk` itself.

## Readable logical reference and adjacent tokens

The raw same-file data region contains:

| Raw offset | Readable bytes | Classification |
|---:|---|---|
| `0x151` | `data/binoutput_1.asb` | Proven logical resource reference; immediately followed by byte `0x7c` |
| `0x184` | `57622372h` | Opaque printable run. A little-endian value `8` immediately precedes its first eight bytes, but no parser-confirmed meaning is assigned to either the eight digits or the following `h` byte |
| `0x196` | `79e12bdb` | Opaque 8-character hexadecimal-looking token |
| `0x1a5` | `c6fbf8b7` | Opaque 8-character hexadecimal-looking token |

The three tokens are not labelled hashes or block IDs because no consumer or table mapping proved those meanings.

Exact tests found none of the path or tokens in:

- `pkg_version` except for the physical `26986803.blk` row
- `data_versions_streaming` except for the same physical row
- `res_versions_streaming`
- `svc_catalog`
- `ctable_streaming.dat`, as ASCII, UTF-16LE, relevant little-/big-endian 32-bit candidates, raw MD5, or the manifest's 64-bit hash
- any LunaGC JSON, Lua, Java, proto, or text resource

Decimal, hexadecimal, and byte-swapped numeric interpretations of the three tokens do not match an existing BLK filename in buckets `00` through `15`.

## Is the 760-byte file only metadata?

Not at the outer BLB layer. It is a complete BLB container with a same-file data region beginning at `0x91`; all outer-loader reads remain in that stream.

It is still possible that the inner `data/binoutput_1.asb` object is a Unity-level catalogue or dependency bundle, but proving that requires parsing the protected initial serialized bytes. The readable suffix alone does not establish that role.

The 123,031,719-byte `blocks/00/24230448.blk` is adjacent in `data_versions_streaming`, but adjacency is the only relationship. Exact probes in both directions found no ASB path, ID, token, MD5, or manifest-hash link. It is therefore **not** identified as the payload.

No larger payload BLB can be named from the available readable evidence. Naming one would be a guess.

## Normal-reader boundary and quest-data result

The installed GenshinStudio fork recognizes the older null-terminated `blk` magic (`62 6c 6b 00`) and rejects this version-5 `Blb\x03` file as `not a blk`. It therefore cannot expose the contained serialized object through its normal supported path.

The 760-byte raw file contains no readable occurrence of:

- `Quest` or `MainQuest`
- `Talk`
- `TextMap`
- `AdventureHandbook`
- `Investigation`
- `Domain`
- `Lua` or `.lua`
- `QuestExcelConfigData` or `MainQuestExcelConfigData`

Consequently, no Quest, Talk, TextMap, Adventure Handbook/investigation, domain, or Lua row/ID was recovered, and there is nothing new to merge or cross-reference into LunaGC.

## Final resolution

`data/binoutput_1.asb` is a readable logical reference inside the same-file data region of `blocks/00/26986803.blk`. The version-5 loader proves that this BLB's block data is read from that same physical stream. The internal header and the start of each block require a client transform, which is the protected payload boundary for this read-only analysis. No evidence resolves the ASB to a second, larger BLB, and no serialized quest or Adventure Handbook data opens normally.
