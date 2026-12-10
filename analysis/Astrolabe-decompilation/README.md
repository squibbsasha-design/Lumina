# Astrolabe.dll decompilation

Source: `C:\Users\Angel\Downloads\rust\Astrolabe.dll`

SHA-256: `8F55E22B8BEA9D24A18DFBDEB80D3146E4B66C04B7DCB190C55950EE14FE5F96`

## Result

Ghidra identified 2,518 non-external functions. It produced best-effort C pseudocode for 2,501 functions; 17 functions timed out or produced an unrecoverable varnode error and are listed separately. The DLL was analyzed statically and was never executed.

The DLL is an x64 native Rust build, not encrypted or packed. Most original Rust function names, local variable names, comments, modules and type information were stripped during compilation, so the C output is a behavioral reconstruction rather than buildable original source.

## Proven initialization flow

- The exported `DllMain` is at `0x180001300` and runs its initialization only for `DLL_PROCESS_ATTACH` (`reason == 1`).
- `DllMain` initializes Rust runtime/thread state and starts a background worker using `CreateThread`.
- `FUN_18000c120` references the embedded banner, maintainer text, `HYPass.dll`, and `NtProtectVirtualMemory`.
- The patch dynamically resolves `NtProtectVirtualMemory`, consistent with changing executable memory protections before installing in-process hooks.
- The HYPass path waits for `HYPass.dll` to be loaded and verifies its `MZ` and `PE` headers before continuing.
- `FUN_18000a7f0` and `FUN_18000ad20` reference `sdkpublic.hexenzirkel.dev`. The adjacent embedded host list includes HoYoverse/miHoYo SDK domains, supporting SDK request interception or redirection.
- Embedded Rust dependencies include `patternscan`, `ilhook`, `iced-x86`, Tokio, Reqwest, Hyper and Schannel. Together they support signature scanning, inline hook relocation, asynchronous HTTP and Windows TLS.

This proves the mechanism at a high level. It does not prove every request body, remote response, or encryption transformation without additional manual function naming and data-flow work.

## Files

- `Astrolabe.decompiled.c` — complete best-effort C pseudocode
- `Astrolabe.focused.c` — entry point and high-interest patch functions
- `Astrolabe.functions.csv` — address, generated name, inferred signature, size and success status
- `Astrolabe.decompile-failures.txt` — the 17 functions not cleanly decompiled
- `Astrolabe.interesting-string-xrefs.csv` — distinctive strings mapped to referencing code/functions
- `Astrolabe.gpr` / `Astrolabe.rep` are not included; the reusable Ghidra project remains under the separate analysis workspace

## Trust notes

The DLL has no Authenticode signature or version resource. Windows Defender reported no threats, but that is not proof of safety. Static inspection found expected in-process hooking, memory-protection and network behavior for a private-server patch; the exact SHA-256 had no public reputation result when checked.
