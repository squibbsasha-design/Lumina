// @category Analysis

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.mem.Memory;
import ghidra.program.model.mem.MemoryBlock;

import java.nio.charset.StandardCharsets;

public class GhidraBlb03Probe extends GhidraScript {
    private static final byte[] BLB03 = new byte[] {0x42, 0x6c, 0x62, 0x03};
    private static final String[] TERMS = {
        "ctable_streaming.dat", "res_versions_streaming", "data_versions_streaming",
        "svc_catalog", "StreamingAssets", "AssetBundle", "blocks/", ".blk"
    };

    @Override
    public void run() throws Exception {
        println("PROGRAM=" + currentProgram.getExecutablePath());
        findPattern("Blb\\x03", BLB03);
        for (String term : TERMS) {
            findPattern(term + " ASCII", term.getBytes(StandardCharsets.US_ASCII));
            findPattern(term + " UTF16LE", term.getBytes(StandardCharsets.UTF_16LE));
        }
    }

    private void findPattern(String label, byte[] pattern) throws Exception {
        Memory memory = currentProgram.getMemory();
        int count = 0;
        for (MemoryBlock block : memory.getBlocks()) {
            if (!block.isInitialized()) {
                continue;
            }
            Address cursor = block.getStart();
            while (cursor != null && cursor.compareTo(block.getEnd()) <= 0 && !monitor.isCancelled()) {
                Address hit = memory.findBytes(cursor, block.getEnd(), pattern, null, true, monitor);
                if (hit == null) {
                    break;
                }
                println("HIT label=" + label + " address=" + hit + " block=" + block.getName() +
                    " executable=" + block.isExecute());
                if (label.equals("Blb\\x03")) {
                    printHexContext(memory, hit, block);
                }
                count++;
                cursor = hit.add(1);
            }
        }
        println("COUNT label=" + label + " value=" + count);
    }

    private void printHexContext(Memory memory, Address hit, MemoryBlock block) throws Exception {
        long before = Math.min(48, hit.subtract(block.getStart()));
        long after = Math.min(80, block.getEnd().subtract(hit));
        Address start = hit.subtract(before);
        int length = (int) (before + after + 1);
        byte[] bytes = new byte[length];
        memory.getBytes(start, bytes);
        StringBuilder text = new StringBuilder();
        for (byte value : bytes) {
            text.append(String.format("%02x", value & 0xff));
        }
        println("  CONTEXT start=" + start + " hitOffset=" + before + " hex=" + text);
    }
}
