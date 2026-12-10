import fs from "node:fs";
import path from "node:path";

const animeDir =
  "C:/Users/Angel/Downloads/genshin 7.0 recources/animegamedata2-main/BinOutput/Quest";
const liveDir =
  "C:/Users/Angel/Downloads/genshin 7.0/LunaGC_7.0.0-latest/LunaGC_7.0.0-latest/resources/BinOutput/Quest";

const names = fs
  .readdirSync(animeDir)
  .filter((name) => name.endsWith(".json") && fs.existsSync(path.join(liveDir, name)))
  .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));

const pairs = names.flatMap((name) => {
  try {
    return [
      {
        name,
        raw: JSON.parse(fs.readFileSync(path.join(animeDir, name), "utf8")),
        normalized: JSON.parse(fs.readFileSync(path.join(liveDir, name), "utf8")),
      },
    ];
  } catch {
    return [];
  }
});

const same = (left, right) => JSON.stringify(left) === JSON.stringify(right);
const scalar = (value) => value === null || !["object", "undefined"].includes(typeof value);

function scalarEvidence(normalizedField) {
  const applicable = pairs.filter(
    ({ normalized }) =>
      Object.hasOwn(normalized, normalizedField) && scalar(normalized[normalizedField]),
  );
  const rawKeys = [...new Set(pairs.flatMap(({ raw }) => Object.keys(raw)))];
  return rawKeys
    .map((rawKey) => ({
      rawKey,
      matches: applicable.filter(
        ({ raw, normalized }) =>
          Object.hasOwn(raw, rawKey) && same(raw[rawKey], normalized[normalizedField]),
      ).length,
      total: applicable.length,
    }))
    .filter(({ matches }) => matches > 0)
    .sort((a, b) => b.matches - a.matches || a.rawKey.localeCompare(b.rawKey))
    .slice(0, 5);
}

function arrayEvidence(normalizedField) {
  const applicable = pairs.filter(
    ({ normalized }) =>
      Array.isArray(normalized[normalizedField]) && normalized[normalizedField].length > 0,
  );
  const rawKeys = [...new Set(pairs.flatMap(({ raw }) => Object.keys(raw)))];
  return rawKeys
    .map((rawKey) => ({
      rawKey,
      matches: applicable.filter(
        ({ raw, normalized }) =>
          Array.isArray(raw[rawKey]) && same(raw[rawKey], normalized[normalizedField]),
      ).length,
      total: applicable.length,
    }))
    .filter(({ matches }) => matches > 0)
    .sort((a, b) => b.matches - a.matches || a.rawKey.localeCompare(b.rawKey))
    .slice(0, 5);
}

function objectArrayContainerEvidence(normalizedField) {
  const applicable = pairs.filter(
    ({ normalized }) =>
      Array.isArray(normalized[normalizedField]) && normalized[normalizedField].length > 0,
  );
  const rawKeys = [...new Set(pairs.flatMap(({ raw }) => Object.keys(raw)))];
  return rawKeys
    .map((rawKey) => ({
      rawKey,
      lengthMatches: applicable.filter(
        ({ raw, normalized }) =>
          Array.isArray(raw[rawKey]) && raw[rawKey].length === normalized[normalizedField].length,
      ).length,
      total: applicable.length,
    }))
    .filter(({ lengthMatches }) => lengthMatches > 0)
    .sort((a, b) => b.lengthMatches - a.lengthMatches || a.rawKey.localeCompare(b.rawKey))
    .slice(0, 8);
}

function nestedEvidence(normalizedContainer, rawContainer, normalizedField) {
  const aligned = [];
  for (const { raw, normalized } of pairs) {
    const normalRows = normalized[normalizedContainer];
    const rawRows = raw[rawContainer];
    if (
      !Array.isArray(normalRows) ||
      !Array.isArray(rawRows) ||
      normalRows.length === 0 ||
      normalRows.length !== rawRows.length
    ) {
      continue;
    }
    for (let index = 0; index < normalRows.length; index++) {
      if (
        normalRows[index] &&
        rawRows[index] &&
        Object.hasOwn(normalRows[index], normalizedField) &&
        scalar(normalRows[index][normalizedField])
      ) {
        aligned.push({ normalized: normalRows[index], raw: rawRows[index] });
      }
    }
  }
  const rawKeys = [...new Set(aligned.flatMap(({ raw }) => Object.keys(raw)))];
  return rawKeys
    .map((rawKey) => ({
      rawKey,
      matches: aligned.filter(
        ({ raw, normalized }) =>
          Object.hasOwn(raw, rawKey) && same(raw[rawKey], normalized[normalizedField]),
      ).length,
      total: aligned.length,
    }))
    .filter(({ matches }) => matches > 0)
    .sort((a, b) => b.matches - a.matches || a.rawKey.localeCompare(b.rawKey))
    .slice(0, 5);
}

const result = {
  commonFileCount: pairs.length,
  scalar: Object.fromEntries(
    ["id", "series", "type", "titleTextMapHash"].map((field) => [
      field,
      scalarEvidence(field),
    ]),
  ),
  arrays: Object.fromEntries(
    ["suggestTrackMainQuestList", "rewardIdList", "preloadLuaList"].map((field) => [
      field,
      arrayEvidence(field),
    ]),
  ),
  containers: {
    subQuests: objectArrayContainerEvidence("subQuests"),
    talks: objectArrayContainerEvidence("talks"),
  },
  subQuests: Object.fromEntries(
    ["subId", "order", "isMpBlock", "isRewind", "finishParent"].map((field) => [
      field,
      nestedEvidence("subQuests", "EBNBLBEIFFJ", field),
    ]),
  ),
  talks: Object.fromEntries(
    ["id", "heroTalk"].map((field) => [
      field,
      nestedEvidence("talks", "OJACLOOEAMG", field),
    ]),
  ),
};

console.log(JSON.stringify(result, null, 2));
