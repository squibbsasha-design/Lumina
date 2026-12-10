import fs from "node:fs";
import path from "node:path";

const workspace = "C:/Users/Angel/Downloads/genshin 7.0";
const serverRoot = `${workspace}/LunaGC_7.0.0-latest/LunaGC_7.0.0-latest`;
const resources = `${serverRoot}/resources`;
const packageRoot = `${workspace}/quest-packages/capture-20260830`;
const outputRoot = `${packageRoot}/enriched-quest-data`;
const parentQuestIds = [354, 355, 356, 360, 467, 20507];

const readJson = (file) => JSON.parse(fs.readFileSync(file, "utf8"));
const writeJson = (file, value) => {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, `${JSON.stringify(value, null, 2)}\n`, "utf8");
};

function walk(root, suffix = "") {
  if (!fs.existsSync(root)) return [];
  const files = [];
  const stack = [root];
  while (stack.length) {
    const current = stack.pop();
    for (const entry of fs.readdirSync(current, { withFileTypes: true })) {
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) stack.push(full);
      else if (!suffix || full.endsWith(suffix)) files.push(full);
    }
  }
  return files;
}

function visit(value, callback, key = "") {
  if (Array.isArray(value)) {
    for (const item of value) visit(item, callback, key);
    return;
  }
  if (!value || typeof value !== "object") return;
  for (const [childKey, childValue] of Object.entries(value)) {
    callback(childKey, childValue, value);
    visit(childValue, callback, childKey);
  }
}

function integerValues(value) {
  if (Number.isInteger(value)) return [value];
  if (Array.isArray(value)) return value.flatMap(integerValues);
  if (typeof value === "string") {
    return [...value.matchAll(/\d+/g)].map((match) => Number(match[0]));
  }
  return [];
}

function collectTextHashes(...roots) {
  const hashes = new Set();
  for (const root of roots) {
    visit(root, (key, value) => {
      if (/TextMapHash$/i.test(key)) {
        for (const number of integerValues(value)) if (number > 0) hashes.add(number);
      }
    });
  }
  return hashes;
}

function collectRewardIds(root) {
  const ids = new Set();
  visit(root, (key, value) => {
    if (/rewardId(List)?$/i.test(key)) {
      for (const number of integerValues(value)) if (number > 0) ids.add(number);
    }
  });
  return ids;
}

function collectTalkIds(quest) {
  const ids = new Set((quest.talks ?? []).map((talk) => Number(talk.id)).filter(Boolean));
  visit(quest, (key, value, container) => {
    if (key !== "type" || typeof value !== "string") return;
    if (!value.includes("COMPLETE_TALK") && !value.includes("COMPLETE_ANY_TALK")) return;
    for (const number of integerValues(container.param ?? [])) if (number > 0) ids.add(number);
    for (const number of integerValues(container.param_str ?? "")) if (number > 0) ids.add(number);
  });
  return ids;
}

function collectTypes(...roots) {
  const types = new Set();
  for (const root of roots) {
    visit(root, (key, value) => {
      if (key === "type" && typeof value === "string" && /^(QUEST_(?:COND|CONTENT|EXEC)|TALK_EXEC)_/.test(value)) {
        if (!value.endsWith("_NONE")) types.add(value);
      }
    });
  }
  return [...types].sort();
}

function handlerSets() {
  const questRoot = `${serverRoot}/src/main/java/emu/grasscutter/game/quest`;
  const roots = {
    condition: `${questRoot}/conditions`,
    content: `${questRoot}/content`,
    exec: `${questRoot}/exec`,
    talkExec: `${serverRoot}/src/main/java/emu/grasscutter/game/talk/exec`,
  };
  const sets = Object.fromEntries(Object.keys(roots).map((key) => [key, new Set()]));
  for (const [kind, root] of Object.entries(roots)) {
    for (const file of walk(root, ".java")) {
      const source = fs.readFileSync(file, "utf8");
      for (const token of source.match(/(?:QUEST_(?:COND|CONTENT|EXEC)|TALK_EXEC)_[A-Z0-9_]+/g) ?? []) {
        if (!token.endsWith("_NONE")) sets[kind].add(token);
      }
    }
  }
  return sets;
}

function implementationSetFor(type, sets) {
  if (type.startsWith("QUEST_COND_")) return sets.condition;
  if (type.startsWith("QUEST_CONTENT_")) return sets.content;
  if (type.startsWith("QUEST_EXEC_")) return sets.exec;
  if (type.startsWith("TALK_EXEC_")) return sets.talkExec;
  return new Set();
}

function collectGroupIds(...roots) {
  const ids = new Set();
  for (const root of roots) {
    visit(root, (key, value, container) => {
      if (key !== "type" || typeof value !== "string") return;
      if (!value.includes("GROUP") && !value.includes("LUA")) return;
      for (const number of integerValues(container.param ?? [])) {
        if (number >= 10_000_000 && number < 1_000_000_000) ids.add(number);
      }
      for (const number of integerValues(container.param_str ?? "")) {
        if (number >= 10_000_000 && number < 1_000_000_000) ids.add(number);
      }
    });
  }
  return ids;
}

fs.mkdirSync(outputRoot, { recursive: true });

const questDefinitions = new Map(
  parentQuestIds.map((id) => [id, readJson(`${resources}/BinOutput/Quest/${id}.json`)]),
);
const targetTalkIds = new Set();
for (const quest of questDefinitions.values()) {
  for (const id of collectTalkIds(quest)) targetTalkIds.add(id);
}

const questExcel = readJson(`${resources}/ExcelBinOutput/QuestExcelConfigData.json`);
const mainQuestExcel = readJson(`${resources}/ExcelBinOutput/MainQuestExcelConfigData.json`);
const rewardExcel = readJson(`${resources}/ExcelBinOutput/RewardExcelConfigData.json`);

const talkExcelAll = readJson(`${resources}/ExcelBinOutput/TalkExcelConfigData.json`);
const targetTalkRows = talkExcelAll.filter((row) => targetTalkIds.has(Number(row.id)));

const textMapEn = readJson(`${resources}/TextMap/TextMapEN.json`);
const handlers = handlerSets();

const sceneScriptIndex = new Map();
for (const file of walk(`${resources}/Scripts/Scene`, ".lua")) {
  const match = path.basename(file).match(/_group(\d+)\.lua$/);
  if (match) sceneScriptIndex.set(Number(match[1]), file);
}

const index = [];
for (const parentId of parentQuestIds) {
  const quest = questDefinitions.get(parentId);
  const questDirectory = `${outputRoot}/${parentId}`;
  fs.mkdirSync(questDirectory, { recursive: true });

  const subQuestIds = new Set((quest.subQuests ?? []).map((row) => Number(row.subId)));
  const questRows = questExcel.filter(
    (row) => Number(row.mainId) === parentId || subQuestIds.has(Number(row.subId)),
  );
  const mainQuestRow = mainQuestExcel.find((row) => Number(row.id) === parentId) ?? null;
  const talkIds = collectTalkIds(quest);
  const talkRows = targetTalkRows.filter((row) => talkIds.has(Number(row.id)));
  const rewardIds = collectRewardIds(quest);
  const rewardRows = rewardExcel.filter((row) => rewardIds.has(Number(row.rewardId)));
  const textHashes = collectTextHashes(quest, questRows, mainQuestRow, talkRows);
  const localizedText = Object.fromEntries(
    [...textHashes]
      .sort((a, b) => a - b)
      .filter((hash) => Object.hasOwn(textMapEn, String(hash)))
      .map((hash) => [String(hash), textMapEn[String(hash)]]),
  );

  const types = collectTypes(quest, questRows, talkRows);
  const missingHandlers = types.filter((type) => !implementationSetFor(type, handlers).has(type));
  const groupIds = collectGroupIds(quest, questRows, talkRows);
  const sceneScripts = [];
  for (const groupId of groupIds) {
    const source = sceneScriptIndex.get(groupId);
    if (!source) continue;
    const relative = path.relative(`${resources}/Scripts`, source).replaceAll("\\", "/");
    const destination = `${questDirectory}/scene-scripts/${relative}`;
    fs.mkdirSync(path.dirname(destination), { recursive: true });
    fs.copyFileSync(source, destination);
    sceneScripts.push({ groupId, file: `scene-scripts/${relative}` });
  }

  const captureSource = `${packageRoot}/focused-parent-quests/parent-${parentId}.jsonl`;
  const captureDestination = `${questDirectory}/capture-events.jsonl`;
  if (fs.existsSync(captureSource)) fs.copyFileSync(captureSource, captureDestination);

  writeJson(`${questDirectory}/quest.json`, quest);
  writeJson(`${questDirectory}/quest-excel.json`, questRows);
  writeJson(`${questDirectory}/main-quest-excel.json`, mainQuestRow);
  writeJson(`${questDirectory}/talk-excel.json`, talkRows);
  writeJson(`${questDirectory}/reward-excel.json`, rewardRows);
  writeJson(`${questDirectory}/textmap-en.json`, localizedText);

  const completeness = {
    normalizedQuestDefinition: true,
    mainQuestExcelRow: Boolean(mainQuestRow),
    questExcelRows: questRows.length,
    expectedSubQuestRows: subQuestIds.size,
    allSubQuestRowsPresent: [...subQuestIds].every((id) => questRows.some((row) => Number(row.subId) === id)),
    referencedTalkIds: [...talkIds].sort((a, b) => a - b),
    talkRowsFound: talkRows.map((row) => Number(row.id)).sort((a, b) => a - b),
    allTalkRowsPresent: [...talkIds].every((id) => talkRows.some((row) => Number(row.id) === id)),
    referencedRewardIds: [...rewardIds].sort((a, b) => a - b),
    rewardRowsFound: rewardRows.map((row) => Number(row.rewardId)).sort((a, b) => a - b),
    allRewardRowsPresent: [...rewardIds].every((id) => rewardRows.some((row) => Number(row.rewardId) === id)),
    referencedTextMapHashes: textHashes.size,
    localizedEnglishHashesFound: Object.keys(localizedText).length,
    allEnglishTextHashesPresent: [...textHashes].every((hash) => Object.hasOwn(textMapEn, String(hash))),
    questTypesUsed: types,
    missingServerHandlers: missingHandlers,
    explicitSceneGroupIds: [...groupIds].sort((a, b) => a - b),
    sceneScriptsFound: sceneScripts,
    actorLuaPath: quest.luaPath ?? "",
    actorLuaIncluded: false,
    captureTimelineIncluded: fs.existsSync(captureSource),
    notes: [
      "Actor/Quest Lua and client performance/cutscene assets are not present in LunaGC's server resource tree.",
      "Talk rows describe server talk entry points; full rendered dialogue/cutscene content remains client-side.",
      "A data-complete quest can still fail at runtime when LunaGC lacks a referenced condition, content, exec, or scene-script handler.",
    ],
  };
  writeJson(`${questDirectory}/completeness.json`, completeness);

  index.push({
    parentQuestId: parentId,
    type: quest.type ?? "",
    subQuestCount: subQuestIds.size,
    talkCount: talkRows.length,
    rewardCount: rewardRows.length,
    captureEventCount: fs.existsSync(captureSource)
      ? fs.readFileSync(captureSource, "utf8").trim().split(/\r?\n/).filter(Boolean).length
      : 0,
    missingServerHandlers: missingHandlers,
    allStaticRowsPresent:
      completeness.mainQuestExcelRow &&
      completeness.allSubQuestRowsPresent &&
      completeness.allTalkRowsPresent &&
      completeness.allRewardRowsPresent,
    directory: String(parentId),
  });
}

writeJson(`${outputRoot}/index.json`, {
  schemaVersion: 1,
  packageType: "luna-enriched-quest-data",
  source: "Local LunaGC 7.0 resources plus sanitized packet timelines",
  quests: index,
  limitations: [
    "This package provides static server quest data and observed runtime timelines, not redistributed client assets.",
    "Actor Lua, performance/cutscene content, audio, models, and textures are not included.",
    "Missing server handlers listed per quest require code implementation before the corresponding path is guaranteed playable.",
  ],
});

console.log(JSON.stringify({ outputRoot, quests: index }, null, 2));
