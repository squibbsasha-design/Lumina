// @category Analysis

import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.mem.MemoryBlock;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public class GhidraLoaderReferences extends GhidraScript {
    private static final long[] BLB_SITES = {
        0x14151aa02L, 0x14151aa49L, 0x14151b553L, 0x14151b58eL
    };

    private static final Map<Long, Long> KNOWN_LEAF_STARTS = Map.of(
        0x14151aa02L, 0x14151aa00L,
        0x14151aa49L, 0x14151aa19L,
        0x14151b553L, 0x14151b360L,
        0x14151b58eL, 0x14151b360L
    );

    @Override
    public void run() throws Exception {
        println("PROGRAM=" + currentProgram.getExecutablePath());
        currentProgram.getFunctionManager().removeFunction(toAddr(0x1410ce5b7L));
        currentProgram.getFunctionManager().removeFunction(toAddr(0x141619be4L));
        currentProgram.getFunctionManager().removeFunction(toAddr(0x14151b200L));
        printAsciiContext(toAddr(0x143992aacL), 96);
        Map<Long, String> targets = new LinkedHashMap<>();
        targets.put(0x143992aacL, ".blk");
        targets.put(0x143971870L, "StreamingAssets#1");
        targets.put(0x1439c9e81L, "StreamingAssets#2");
        targets.put(0x1439c9f29L, "StreamingAssets#3");
        targets.put(0x14151aa00L, "FUNC:Blb3Validate");
        targets.put(0x14151b200L, "FUNC:BlbOpenWrapper");
        targets.put(0x14151b360L, "FUNC:BlbStreamLoad");
        targets.put(0x1417a8aa0L, "FUNC:StreamingAssetsRoot");

        Set<Function> functions = new LinkedHashSet<>();
        for (long site : BLB_SITES) {
            Address address = toAddr(site);
            Function function = resolveAndDisassemble(address);
            println("BLB_SITE address=" + address + " function=" + format(function));
            if (function != null) {
                functions.add(function);
            }
        }

        for (MemoryBlock block : currentProgram.getMemory().getBlocks()) {
            if (!block.isInitialized() || !block.isExecute() || block.getSize() > Integer.MAX_VALUE) {
                continue;
            }
            byte[] bytes = new byte[(int) block.getSize()];
            block.getBytes(block.getStart(), bytes);
            for (int i = 0; i + 4 <= bytes.length; i++) {
                int displacement = (bytes[i] & 0xff) |
                    ((bytes[i + 1] & 0xff) << 8) |
                    ((bytes[i + 2] & 0xff) << 16) |
                    (bytes[i + 3] << 24);
                long displacementAddress = block.getStart().getOffset() + i;
                long target = displacementAddress + 4 + displacement;
                String label = targets.get(target);
                if (label == null) {
                    continue;
                }
                int preceding = i == 0 ? -1 : bytes[i - 1] & 0xff;
                if (label.startsWith("FUNC:") && preceding != 0xe8) {
                    continue;
                }
                Address from = toAddr(preceding == 0xe8 ? displacementAddress - 1 : displacementAddress);
                Function function = resolveAndDisassemble(from);
                println((preceding == 0xe8 ? "DIRECT_CALL" : "RIP_DISP") + " label=" + label +
                    " from=" + from + " function=" + format(function));
                if (function != null) {
                    functions.add(function);
                }
            }
        }

        DecompInterface decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);
        for (Function function : functions) {
            DecompileResults result = decompiler.decompileFunction(function, 90, monitor);
            println("DECOMPILE function=" + format(function));
            if (result.decompileCompleted()) {
                println(result.getDecompiledFunction().getC());
            } else {
                println("  ERROR=" + result.getErrorMessage());
            }
        }
        decompiler.dispose();
    }

    private String format(Function function) {
        return function == null ? "<none>" : function.getEntryPoint() + " " + function.getName();
    }

    private void printAsciiContext(Address center, int radius) throws Exception {
        Address start = center.subtract(radius);
        byte[] bytes = new byte[radius * 2 + 1];
        currentProgram.getMemory().getBytes(start, bytes);
        StringBuilder text = new StringBuilder();
        for (byte value : bytes) {
            int unsigned = value & 0xff;
            text.append(unsigned >= 0x20 && unsigned <= 0x7e ? (char) unsigned : '.');
        }
        println("ASCII_CONTEXT center=" + center + " text=" + text);
    }

    private Function resolveAndDisassemble(Address address) throws Exception {
        Function existing = currentProgram.getFunctionManager().getFunctionContaining(address);
        if (existing != null) {
            return existing;
        }
        Long knownStart = KNOWN_LEAF_STARTS.get(address.getOffset());
        Address start = knownStart == null ? findStartAfterPadding(address, 0x4000) : toAddr(knownStart);
        if (start == null) {
            return null;
        }
        println("  CODE_START target=" + address + " start=" + start);
        disassemble(start);
        Function function = currentProgram.getFunctionManager().getFunctionAt(start);
        if (function == null) {
            function = createFunction(start, null);
        }
        return function;
    }

    private Address findStartAfterPadding(Address address, int maximumDistance) throws Exception {
        Address cursor = address.subtract(1);
        Address runEnd = null;
        int runLength = 0;
        for (int distance = 0; distance < maximumDistance; distance++, cursor = cursor.subtract(1)) {
            int value = currentProgram.getMemory().getByte(cursor) & 0xff;
            if (value == 0xcc) {
                if (runEnd == null) {
                    runEnd = cursor;
                }
                runLength++;
            } else {
                if (runLength >= 3) {
                    return runEnd.add(1);
                }
                runEnd = null;
                runLength = 0;
            }
        }
        return null;
    }

    private long[] findPdataBounds(Address address) throws Exception {
        MemoryBlock pdata = currentProgram.getMemory().getBlock(".pdata");
        if (pdata == null) {
            return null;
        }
        long imageBase = currentProgram.getImageBase().getOffset();
        long rva = address.getOffset() - imageBase;
        long bestBegin = 0;
        long bestEnd = 0;
        long bestSpan = Long.MAX_VALUE;
        for (Address cursor = pdata.getStart(); cursor.add(11).compareTo(pdata.getEnd()) <= 0;
             cursor = cursor.add(12)) {
            long begin = Integer.toUnsignedLong(currentProgram.getMemory().getInt(cursor));
            long end = Integer.toUnsignedLong(currentProgram.getMemory().getInt(cursor.add(4)));
            long span = end - begin;
            if (begin <= rva && rva < end && span > 0 && span < bestSpan) {
                bestBegin = begin;
                bestEnd = end;
                bestSpan = span;
            }
        }
        return bestSpan == Long.MAX_VALUE ? null :
            new long[] {imageBase + bestBegin, imageBase + bestEnd};
    }
}
