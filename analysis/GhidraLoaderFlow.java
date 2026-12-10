// @category Analysis

import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Data;
import ghidra.program.model.listing.Function;
import ghidra.program.model.symbol.Reference;

import java.util.LinkedHashSet;
import java.util.Set;

public class GhidraLoaderFlow extends GhidraScript {
    private static final String[] TERMS = {
        "Blb", ".blk", "blocks/", "ctable", "AssetBundle", "StreamingAssets",
        "res_versions_streaming", "data_versions_streaming", "svc_catalog"
    };

    @Override
    public void run() throws Exception {
        println("PROGRAM=" + currentProgram.getExecutablePath());
        Set<Function> functions = new LinkedHashSet<>();
        var dataIterator = currentProgram.getListing().getDefinedData(true);
        while (dataIterator.hasNext() && !monitor.isCancelled()) {
            Data data = dataIterator.next();
            Object value = data.getValue();
            if (value == null) {
                continue;
            }
            String text = value.toString();
            for (String term : TERMS) {
                if (!text.contains(term)) {
                    continue;
                }
                println("STRING address=" + data.getAddress() + " term=" + term + " value=" + text);
                for (Reference reference : getReferencesTo(data.getAddress())) {
                    Address from = reference.getFromAddress();
                    Function function = currentProgram.getFunctionManager().getFunctionContaining(from);
                    println("  XREF from=" + from + " function=" +
                        (function == null ? "<none>" : function.getEntryPoint() + " " + function.getName()));
                    if (function != null) {
                        functions.add(function);
                    }
                }
                break;
            }
        }

        DecompInterface decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);
        for (Function function : functions) {
            DecompileResults result = decompiler.decompileFunction(function, 60, monitor);
            println("DECOMPILE function=" + function.getEntryPoint() + " " + function.getName());
            if (result.decompileCompleted()) {
                println(result.getDecompiledFunction().getC());
            } else {
                println("  ERROR=" + result.getErrorMessage());
            }
        }
        decompiler.dispose();
    }
}
