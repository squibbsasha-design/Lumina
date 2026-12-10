// @category Analysis

import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.symbol.Reference;

public class GhidraBinoutputTrace extends GhidraScript {
    private static final long[] FUNCTION_STARTS = {
        0x140883470L, // transform invoked while opening the version-5 internal header
        0x14151aa00L, // Blb3 validator
        0x14151b200L, // open wrapper
        0x14151b360L, // version-4/version-5 stream loader
        0x14151bcb0L, // reads logical-file data through runtime block descriptors
        0x14151d7d0L,
        0x1415239d0L,
        0x141959470L,
        0x141959bf0L
    };

    @Override
    public void run() throws Exception {
        DecompInterface decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);

        for (long raw : FUNCTION_STARTS) {
            Address start = toAddr(raw);
            Function function = currentProgram.getFunctionManager().getFunctionAt(start);
            if (function == null) {
                disassemble(start);
                function = createFunction(start, null);
            }
            println("FUNCTION " + start + " " + (function == null ? "<unresolved>" : function.getName()));
            if (function == null) {
                continue;
            }
            for (Reference reference : getReferencesTo(start)) {
                Function caller = currentProgram.getFunctionManager().getFunctionContaining(reference.getFromAddress());
                println("  XREF " + reference.getFromAddress() + " caller=" +
                    (caller == null ? "<none>" : caller.getEntryPoint() + " " + caller.getName()));
            }
            DecompileResults result = decompiler.decompileFunction(function, 120, monitor);
            if (result.decompileCompleted()) {
                println(result.getDecompiledFunction().getC());
            } else {
                println("  ERROR " + result.getErrorMessage());
            }
        }

        decompiler.dispose();
    }
}
