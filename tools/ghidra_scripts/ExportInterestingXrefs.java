// Maps distinctive embedded strings to the code locations and functions that
// reference them. This makes the stripped Rust pseudocode easier to navigate.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.FunctionManager;
import ghidra.program.model.mem.Memory;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;

import java.io.BufferedWriter;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class ExportInterestingXrefs extends GhidraScript {
    private static final String[] TERMS = {
        "Genshin Impact encryption patch",
        "Maintained by Pamgik & Nholi",
        "https://discord.gg/QTcZRRjFTH",
        "sdkpublic.hexenzirkel.dev",
        "hk4e-sdk-os.hoyoverse.com",
        "hoyoverse.com",
        "mihoyo.com",
        "HYPass.dll",
        "src/modules/hoyopass_http.rs",
        "src/modules/http.rs",
        "src/modules/security.rs",
        "src/logger.rs",
        "NtProtectVirtualMemory"
    };

    private static String csv(String value) {
        if (value == null) {
            return "\"\"";
        }
        return "\"" + value.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\"";
    }

    @Override
    protected void run() throws Exception {
        String[] args = getScriptArgs();
        if (args.length != 1) {
            throw new IllegalArgumentException("Expected one output-directory argument");
        }

        File outputDir = new File(args[0]);
        Files.createDirectories(outputDir.toPath());
        File outputFile = new File(outputDir, "Astrolabe.interesting-string-xrefs.csv");

        Memory memory = currentProgram.getMemory();
        FunctionManager functions = currentProgram.getFunctionManager();
        Address maximum = currentProgram.getMaxAddress();

        try (BufferedWriter output = Files.newBufferedWriter(outputFile.toPath(), StandardCharsets.UTF_8)) {
            output.write("term,string_address,reference_address,function_entry,function_name\n");

            for (String term : TERMS) {
                byte[] needle = term.getBytes(StandardCharsets.UTF_8);
                Address cursor = currentProgram.getMinAddress();
                boolean foundAny = false;

                while (cursor != null && cursor.compareTo(maximum) <= 0 && !monitor.isCancelled()) {
                    Address found = memory.findBytes(cursor, maximum, needle, null, true, monitor);
                    if (found == null) {
                        break;
                    }
                    foundAny = true;
                    boolean referenced = false;
                    ReferenceIterator references = currentProgram.getReferenceManager().getReferencesTo(found);
                    while (references.hasNext()) {
                        referenced = true;
                        Reference reference = references.next();
                        Address from = reference.getFromAddress();
                        Function function = functions.getFunctionContaining(from);
                        output.write(csv(term) + "," + csv(found.toString()) + "," + csv(from.toString()) + ",");
                        output.write(csv(function == null ? "" : function.getEntryPoint().toString()) + ",");
                        output.write(csv(function == null ? "" : function.getName()) + "\n");
                    }
                    if (!referenced) {
                        output.write(csv(term) + "," + csv(found.toString()) + ",\"\",\"\",\"\"\n");
                    }
                    cursor = found.next();
                }

                if (!foundAny) {
                    output.write(csv(term) + ",\"NOT_FOUND\",\"\",\"\",\"\"\n");
                }
            }
        }

        println("Interesting string xrefs written to " + outputFile.getAbsolutePath());
    }
}
