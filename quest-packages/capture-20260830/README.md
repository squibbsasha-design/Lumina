# Genshin 7.0 capture-derived quest reference

This package contains sanitized, structured quest traffic decoded from the
`genshin-live-20260830-225757.pcap` capture. It is intended as implementation
evidence for a server emulator. The enriched section joins those observations
to the matching LunaGC 7.0 quest, talk, reward, localization, and scene-script
records available on this machine.

## Contents

- `quest-events.jsonl`: all 316 decoded quest-related packets in capture order.
- `quest-summary.json`: packet counts, observed quest/parent mappings, and bundle index.
- `focused-parent-quests/`: focused incremental timelines for the six strongest captures.
- `observed-field-map.json`: cautious meanings inferred for still-obfuscated fields.
- `enriched-quest-data/`: one server-data bundle per captured parent quest.
- `SERVER_PATCH.md`: details for the one LunaGC quest action added during validation.
- `server-patches/`: a portable copy of that source patch.
- `manifest.json`: package metadata and limitations.

Each JSONL line is one packet with its capture sequence, direction, command ID,
packet name, header, parse status, and decoded payload. Authentication and login
payloads are not included in this package.

## Enriched server quest data

The directories under `enriched-quest-data/` assemble the normalized quest
definition, matching quest and main-quest rows, referenced talk and reward rows,
available English text, relevant scene/group scripts, and the observed capture
timeline. Every one of the six quests has all referenced static LunaGC rows and
all quest condition/content/exec handlers needed by its data.

| Parent quest | Subquests | Talks | Rewards | Capture events |
| --- | ---: | ---: | ---: | ---: |
| `354` | 5 | 1 | 1 | 36 |
| `355` | 5 | 2 | 1 | 24 |
| `356` | 6 | 2 | 1 | 18 |
| `360` | 4 | 1 | 1 | 28 |
| `467` | 3 | 9 | 1 | 21 |
| `20507` | 2 | 0 | 0 | 9 |

This is full server-side quest data to the extent supported by the local LunaGC
resources. It is not a standalone client-content pack: Actor/Quest Lua,
performance/cutscene content, voice audio, models, textures, and other client
assets are not present. English localization coverage is partial where the
local `TextMapEN.json` has no row for a referenced hash.

## Focused bundles

| Parent quest | Events | What was observed |
| --- | ---: | --- |
| `354` | 36 | Strong sequence across `35401`-`35405`, including progress, state transitions, NPC removal, and parent updates. |
| `355` | 24 | Useful later sequence including `35503`-`35505`, quest entity creation, progress, NPC removal, and parent update. |
| `356` | 18 | Useful sequence across `35601`-`35603`; the final transition for `35603` was not directly observed. |
| `360` | 28 | Strong sequence across `36001`, `36003`, `36004`, and `36005`, including progress and NPC removal. |
| `467` | 21 | Strong sequence across `46701`-`46703`, including state `1 -> 2 -> 3`, progress, NPC removal, and parent updates. |
| `20507` | 9 | Completion of `2050701` plus the `1 -> 2 -> 3` sequence for `2050702` and a parent update. |

State numbers are preserved exactly as captured. They should be mapped against
the emulator's own quest-state enum before implementation.

## What this can support

The package can help implement and verify runtime quest transitions, content
progress, parent/subquest relationships, NPC or gadget creation/removal, and the
order of client requests and server notifications.

The enriched section supplies the static components that exist in the local
LunaGC tree. It cannot reconstruct content absent from both the capture and that
tree, especially client-only quest presentation content.

## Suggested next step

Start with parent quest `467` or `360`, since both have clean multi-stage runtime
sequences. Use `completeness.json` as the coverage report and
`capture-events.jsonl` as the runtime integration-test sequence.
