"""Extract the most relevant functions from the full Ghidra C export."""

from __future__ import annotations

import argparse
import re
from pathlib import Path


FOCUSED_ENTRIES = {
    "1800011f0",  # PE entry point
    "180001300",  # DllMain
    "18000a730",  # wrapper into the core initialization path
    "18000a740",  # wrapper into the HYPass wait/check path
    "18000a7f0",  # custom SDK host string user
    "18000ad20",  # custom SDK host string user
    "18000c120",  # banner, HYPass and NtProtectVirtualMemory references
    "180012a10",  # HYPass module wait/header validation path
}


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()

    text = args.source.read_text(encoding="utf-8")
    starts = list(re.finditer(r"(?m)^/\* ={20,}\r?\n \* Entry: ([0-9a-f]+)\r?$", text))

    selected: list[str] = []
    for index, match in enumerate(starts):
        if match.group(1) not in FOCUSED_ENTRIES:
            continue
        end = starts[index + 1].start() if index + 1 < len(starts) else len(text)
        selected.append(text[match.start() : end].rstrip())

    header = """/*
 * Astrolabe.dll focused Ghidra pseudocode
 *
 * This is best-effort decompiler output, not original Rust source.
 * Anonymous function names, inferred types and control flow may be imperfect.
 */

"""
    args.destination.write_text(header + "\n\n".join(selected) + "\n", encoding="utf-8")
    print(f"Extracted {len(selected)} focused functions to {args.destination}")


if __name__ == "__main__":
    main()
