// @category Analysis

import ghidra.app.decompiler.DecompInterface;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.Function;

public class GhidraBlbPayloadRead extends GhidraScript {
    @Override
    public void run() throws Exception {
        var start = toAddr(0x14151c430L);
        Function function = currentProgram.getFunctionManager().getFunctionAt(start);
        if (function == null) {
            disassemble(start);
            function = createFunction(start, null);
        }
        var decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);
        var result = decompiler.decompileFunction(function, 120, monitor);
        println(result.decompileCompleted() ? result.getDecompiledFunction().getC() : result.getErrorMessage());
        decompiler.dispose();
    }
}
