// Avoid the two expensive switch-recovery passes that produced invalid
// overlapping control-flow for this optimized Rust binary. Core disassembly,
// references, Rust analysis, imports and function discovery remain enabled.

import ghidra.app.script.GhidraScript;

public class ConfigureAstrolabeAnalysis extends GhidraScript {
    @Override
    protected void run() throws Exception {
        setAnalysisOption(currentProgram, "Decompiler Switch Analysis", "false");
        setAnalysisOption(currentProgram, "Decompiler Switch Analysis - One Time", "false");
        println("Disabled unreliable switch-table recovery for Astrolabe.dll");
    }
}
