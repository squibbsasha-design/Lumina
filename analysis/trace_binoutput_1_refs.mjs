import fs from "node:fs";
import path from "node:path";

const root = process.cwd();
const streaming = path.join(root, "GenshinImpact_Data", "StreamingAssets");
const blocksRoot = path.join(streaming, "AssetBundles", "blocks");
const targetPath = path.join(blocksRoot, "00", "26986803.blk");
const ctablePath = path.join(streaming, "ctable_streaming.dat");
const manifests = [
  path.join(root, "pkg_version"),
  path.join(streaming, "res_versions_streaming"),
  path.join(streaming, "data_versions_streaming"),
  path.join(streaming, "svc_catalog"),
];

function allOffsets(haystack, needle) {
  const offsets = [];
  let cursor = 0;
  while (cursor <= haystack.length - needle.length) {
    const at = haystack.indexOf(needle, cursor);
    if (at < 0) break;
    offsets.push(at);
    cursor = at + 1;
  }
  return offsets;
}

function hexOffsets(offsets) {
  return offsets.map((offset) => `0x${offset.toString(16)}`);
}

function u32Bytes(value, littleEndian) {
  const bytes = Buffer.alloc(4);
  littleEndian ? bytes.writeUInt32LE(value >>> 0) : bytes.writeUInt32BE(value >>> 0);
  return bytes;
}

function u64Bytes(value, littleEndian) {
  const bytes = Buffer.alloc(8);
  littleEndian ? bytes.writeBigUInt64LE(value) : bytes.writeBigUInt64BE(value);
  return bytes;
}

const target = fs.readFileSync(targetPath);
const ctable = fs.readFileSync(ctablePath);
const logicalName = "data/binoutput_1.asb";
const adjacentStrings = ["57622372", "57622372h", "79e12bdb", "c6fbf8b7"];
const blockId = 26986803;
const contentHash = 0x56c2e33e0e48b916n;
const md5 = Buffer.from("6aaa09d1d9527f7d5e517640cd6e3486", "hex");

console.log("TARGET_HEADER");
console.log(JSON.stringify({
  path: targetPath,
  size: target.length,
  magicHex: target.subarray(0, 4).toString("hex"),
  field04LE: target.readUInt32LE(4),
  versionLE: target.readUInt32LE(8),
  v5DataStart: target.readUInt32LE(4) + 0x1c,
  logicalNameOffsets: hexOffsets(allOffsets(target, Buffer.from(logicalName, "ascii"))),
}, null, 2));

console.log("\nTARGET_READABLE_TOKENS");
for (const token of [logicalName, ...adjacentStrings]) {
  console.log(`${token}: ${JSON.stringify(hexOffsets(allOffsets(target, Buffer.from(token, "ascii"))))}`);
}

console.log("\nMANIFEST_MATCHES");
for (const manifest of manifests) {
  const text = fs.readFileSync(manifest, "utf8");
  const lines = text.split(/\r?\n/);
  const matches = lines
    .map((line, index) => ({ line: index + 1, text: line }))
    .filter(({ text: line }) =>
      [logicalName, String(blockId), ...adjacentStrings].some((term) => line.includes(term)));
  console.log(JSON.stringify({ path: manifest, matches }, null, 2));
}

const probes = [
  ["logical-ascii", Buffer.from(logicalName, "ascii")],
  ["logical-utf16le", Buffer.from(logicalName, "utf16le")],
  ["block-id-ascii", Buffer.from(String(blockId), "ascii")],
  ["block-id-u32le", u32Bytes(blockId, true)],
  ["block-id-u32be", u32Bytes(blockId, false)],
  ["content-hash-u64le", u64Bytes(contentHash, true)],
  ["content-hash-u64be", u64Bytes(contentHash, false)],
  ["md5-raw", md5],
  ...adjacentStrings.map((value) => [`${value}-ascii`, Buffer.from(value, "ascii")]),
];

for (const textValue of ["57622372", "79e12bdb", "c6fbf8b7"]) {
  const numeric = Number.parseInt(textValue, 16) >>> 0;
  probes.push([`${textValue}-u32le`, u32Bytes(numeric, true)]);
  probes.push([`${textValue}-u32be`, u32Bytes(numeric, false)]);
}

console.log("\nCTABLE_EXACT_PROBES");
for (const [name, bytes] of probes) {
  const offsets = allOffsets(ctable, bytes);
  console.log(JSON.stringify({ name, bytes: bytes.toString("hex"), count: offsets.length, offsets: hexOffsets(offsets.slice(0, 64)) }));
}

const candidateIds = new Set([blockId, 57622372]);
for (const textValue of ["57622372", "79e12bdb", "c6fbf8b7"]) {
  candidateIds.add(Number.parseInt(textValue, 16) >>> 0);
  const raw = Buffer.from(textValue, "hex");
  candidateIds.add(raw.readUInt32LE(0));
  candidateIds.add(raw.readUInt32BE(0));
}

console.log("\nEXACT_CANDIDATE_BLOCK_FILES");
for (const id of [...candidateIds].sort((a, b) => a - b)) {
  const found = [];
  for (let bucket = 0; bucket <= 15; bucket++) {
    const candidate = path.join(blocksRoot, String(bucket).padStart(2, "0"), `${id}.blk`);
    if (fs.existsSync(candidate)) {
      const stat = fs.statSync(candidate);
      found.push({ path: candidate, size: stat.size });
    }
  }
  console.log(JSON.stringify({ id, found }));
}
