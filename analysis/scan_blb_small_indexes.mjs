import fs from "node:fs";
import path from "node:path";

const streamingRoot =
  "C:/Users/Angel/Downloads/genshin 7.0/GenshinImpact_Data/StreamingAssets";
const manifestFiles = {
  pkg_version: "C:/Users/Angel/Downloads/genshin 7.0/pkg_version",
  res_versions_streaming: `${streamingRoot}/res_versions_streaming`,
  data_versions_streaming: `${streamingRoot}/data_versions_streaming`,
};

function walk(directory) {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const fullPath = path.join(directory, entry.name);
    return entry.isDirectory() ? walk(fullPath) : [fullPath];
  });
}

function readJsonLines(file) {
  return fs
    .readFileSync(file, "utf8")
    .split(/\r?\n/)
    .filter(Boolean)
    .flatMap((line) => {
      try {
        return [JSON.parse(line)];
      } catch {
        return [];
      }
    });
}

const manifestMembership = new Map();
for (const [manifest, file] of Object.entries(manifestFiles)) {
  for (const row of readJsonLines(file)) {
    const normalized = String(row.remoteName ?? row.path ?? row.name ?? "")
      .replaceAll("\\", "/")
      .toLowerCase();
    if (!normalized) continue;
    const names = manifestMembership.get(normalized) ?? [];
    names.push(manifest);
    manifestMembership.set(normalized, names);
  }
}

function readableStrings(buffer, minimum = 4) {
  const output = [];
  let start = -1;
  for (let index = 0; index <= buffer.length; index++) {
    const value = index < buffer.length ? buffer[index] : 0;
    const printable = value >= 0x20 && value <= 0x7e;
    if (printable && start < 0) start = index;
    if (!printable && start >= 0) {
      if (index - start >= minimum) {
        output.push({ offset: start, value: buffer.subarray(start, index).toString("ascii") });
      }
      start = -1;
    }
  }
  return output;
}

function classify(strings) {
  const text = strings.map(({ value }) => value).join("\n").toLowerCase();
  if (/data\/binoutput[^\n]*\.asb/.test(text)) return "design-data ASB index candidate";
  if (/\.asb\b/.test(text)) return "asset-bundle index candidate";
  if (/\.usm\b|video|cutscene/.test(text)) return "video metadata candidate";
  return "no readable logical resource path";
}

const files = walk(streamingRoot)
  .filter((file) => file.toLowerCase().endsWith(".blk"))
  .map((file) => ({ file, size: fs.statSync(file).size }))
  .filter(({ size }) => size < 100_000)
  .sort((left, right) => left.size - right.size || left.file.localeCompare(right.file));

const results = files.map(({ file, size }) => {
  const buffer = fs.readFileSync(file);
  const relative = path.relative(path.dirname(streamingRoot), file).replaceAll("\\", "/");
  const manifestKey = `genshinimpact_data/${relative}`.toLowerCase();
  const allStrings = readableStrings(buffer);
  const usefulStrings = allStrings.filter(({ value }) =>
    /\.asb\b|\.usm\b|data\/|binoutput|quest|talk|textmap|scene|group|trigger|nodkrai|snezhnaya/i.test(
      value,
    ),
  );
  const magic = buffer.subarray(0, 4).toString("latin1");
  const headerSize = buffer.length >= 8 ? buffer.readUInt32LE(4) : null;
  const version = buffer.length >= 12 ? buffer.readUInt32LE(8) : null;
  const dataStart = headerSize === null ? null : 12 + headerSize + (version === 5 ? 16 : 0);
  return {
    file,
    size,
    magic: [...buffer.subarray(0, 4)].map((value) => value.toString(16).padStart(2, "0")).join(" "),
    headerSize,
    version,
    dataStart,
    manifests: manifestMembership.get(manifestKey) ?? [],
    category: classify(usefulStrings),
    usefulStrings,
  };
});

console.log(JSON.stringify({ fileCount: results.length, results }, null, 2));
