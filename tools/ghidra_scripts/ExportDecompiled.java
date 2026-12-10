// Exports Ghidra's best-effort C pseudocode for every non-external function.
// The input program is never executed or modified on disk.

import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.FunctionIterator;

import java.io.BufferedWriter;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class ExportDecompiled extends GhidraScript {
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

        List<Function> functions = new ArrayList<>();
        FunctionIterator iterator = currentProgram.getFunctionManager().getFunctions(true);
        while (iterator.hasNext()) {
            Function function = iterator.next();
            if (!function.isExternal()) {
                functions.add(function);
            }
        }

        File pseudocodeFile = new File(outputDir, "Astrolabe.decompiled.c");
        File functionMapFile = new File(outputDir, "Astrolabe.functions.csv");
        File failuresFile = new File(outputDir, "Astrolabe.decompile-failures.txt");

        DecompInterface decompiler = new DecompInterface();
        decompiler.toggleCCode(true);
        decompiler.toggleSyntaxTree(true);
        decompiler.setSimplificationStyle("decompile");
        if (!decompiler.openProgram(currentProgram)) {
            throw new IllegalStateException("Ghidra decompiler could not open the imported program");
        }

        int completed = 0;
        int failed = 0;
        monitor.initialize(functions.size());

        try (BufferedWriter pseudocode = Files.newBufferedWriter(
                    pseudocodeFile.toPath(), StandardCharsets.UTF_8);
             BufferedWriter functionMap = Files.newBufferedWriter(
                    functionMapFile.toPath(), StandardCharsets.UTF_8);
             BufferedWriter failures = Files.newBufferedWriter(
                    failuresFile.toPath(), StandardCharsets.UTF_8)) {

            pseudocode.write("/*\n");
            pseudocode.write(" * Best-effort Ghidra pseudocode for " + currentProgram.getName() + "\n");
            pseudocode.write(" * Language: " + currentProgram.getLanguageID() + "\n");
            pseudocode.write(" * Image base: " + currentProgram.getImageBase() + "\n");
            pseudocode.write(" * Original native Rust names, comments and types are not recoverable.\n");
            pseudocode.write(" */\n\n");

            functionMap.write("entry,name,size_bytes,signature,is_thunk,decompiled\n");

            for (Function function : functions) {
                if (monitor.isCancelled()) {
                    break;
                }

                monitor.setMessage("Decompiling " + function.getName());
                String code = null;
                String error = "";

                long bodySize = function.getBody().getNumAddresses();
                if (bodySize > 32768) {
                    error = "Skipped implausibly large/overlapping function body (" + bodySize + " bytes)";
                } else {
                    try {
                        DecompileResults result = decompiler.decompileFunction(function, 8, monitor);
                        if (result.decompileCompleted() && result.getDecompiledFunction() != null) {
                            code = result.getDecompiledFunction().getC();
                        } else {
                            error = result.getErrorMessage();
                        }
                    } catch (Exception exception) {
                        error = exception.toString();
                    }
                }

                boolean succeeded = code != null && !code.isBlank();
                functionMap.write(csv(function.getEntryPoint().toString()));
                functionMap.write("," + csv(function.getName()));
                functionMap.write("," + function.getBody().getNumAddresses());
                functionMap.write("," + csv(function.getSignature().getPrototypeString()));
                functionMap.write("," + function.isThunk());
                functionMap.write("," + succeeded + "\n");

                pseudocode.write("/* ================================================================\n");
                pseudocode.write(" * Entry: " + function.getEntryPoint() + "\n");
                pseudocode.write(" * Name: " + function.getName() + "\n");
                pseudocode.write(" * Bytes: " + function.getBody().getNumAddresses() + "\n");
                pseudocode.write(" * Signature: " + function.getSignature().getPrototypeString() + "\n");
                pseudocode.write(" * ================================================================ */\n");

                if (succeeded) {
                    pseudocode.write(code);
                    if (!code.endsWith("\n")) {
                        pseudocode.write("\n");
                    }
                    completed++;
                } else {
                    pseudocode.write("/* DECOMPILATION FAILED: " + error.replace("*/", "* /") + " */\n");
                    failures.write(function.getEntryPoint() + " " + function.getName() + ": " + error + "\n");
                    failed++;
                }
                pseudocode.write("\n");

                monitor.incrementProgress(1);
                int processed = completed + failed;
                if (processed % 100 == 0) {
                    pseudocode.flush();
                    functionMap.flush();
                    failures.flush();
                    println("Exported " + processed + " / " + functions.size() + " functions");
                }
            }
        } finally {
            decompiler.dispose();
        }

        println("Pseudocode export complete: " + completed + " succeeded, " + failed + " failed");
        println("Output directory: " + outputDir.getAbsolutePath());
    }
}
