import fs from "node:fs";
import path from "node:path";

const workspace = "C:/Users/Angel/Downloads/genshin 7.0";
const serverRoot = `${workspace}/LunaGC_7.0.0-latest/LunaGC_7.0.0-latest`;
const liveRoot = `${serverRoot}/resources`;
const sourceRoot = "C:/Users/Angel/Downloads/genshin 7.0 recources/animegamedata2-main";
const externalScriptsRoot = "C:/Users/Angel/Downloads/LunaGC-Scripts/Scripts";
const reportsRoot = `${serverRoot}/reports`;

const readJson = (file) => JSON.parse(fs.readFileSync(file, "utf8"));
const readJsonIfPresent = (file, fallback = null) =>
    fs.existsSync(file) ? readJson(file) : fallback;

function regionFor(id) {
    if ((id >= 6000 && id <= 6099) || (id >= 76000 && id <= 76999)) return "Nod-Krai";
    if ((id >= 7000 && id <= 7999) || (id >= 77000 && id <= 77999)) return "Snezhnaya";
    return null;
}

function walkFiles(root, predicate = () => true) {
    if (!fs.existsSync(root)) return [];
    const result = [];
    const stack = [root];
    while (stack.length) {
        const current = stack.pop();
        for (const entry of fs.readdirSync(current, { withFileTypes: true })) {
            const full = path.join(current, entry.name);
            if (entry.isDirectory()) stack.push(full);
            else if (predicate(full)) result.push(full);
        }
    }
    return result;
}

function groupBy(items, keyFn) {
    const result = new Map();
    for (const item of items) {
        const key = keyFn(item);
        if (key == null) continue;
        if (!result.has(key)) result.set(key, []);
        result.get(key).push(item);
    }
    return result;
}

function sourceSubquests(mainId) {
    const file = `${sourceRoot}/BinOutput/Quest/${mainId}.json`;
    const body = readJsonIfPresent(file);
    if (!body) return { file: null, body: null, rows: [] };
    return { file, body, rows: body.subQuests ?? body.EBNBLBEIFFJ ?? [] };
}

function liveQuestBody(mainId) {
    const file = `${liveRoot}/BinOutput/Quest/${mainId}.json`;
    const body = readJsonIfPresent(file);
    if (!body) return { file: null, body: null, rows: [] };
    return { file, body, rows: body.subQuests ?? [] };
}

const subIdOf = (row) => row?.subId ?? row?.KCGAKLCHDCC ?? 0;
const mainIdOf = (row) => row?.mainId ?? row?.BJAAAKHKKKL ?? 0;
const orderOf = (row) => row?.order ?? row?.EMNMIOBCCLL ?? Number.MAX_SAFE_INTEGER;
const descHashOf = (row) => row?.descTextMapHash ?? row?.OANENPOPCFO ?? 0;

function collectQuestTokens(value, result = { cond: new Set(), content: new Set(), exec: new Set() }) {
    if (typeof value === "string") {
        if (/^QUEST_COND_[A-Z0-9_]+$/.test(value) && value !== "QUEST_COND_NONE") result.cond.add(value);
        if (/^QUEST_CONTENT_[A-Z0-9_]+$/.test(value) && value !== "QUEST_CONTENT_NONE") result.content.add(value);
        if (/^QUEST_EXEC_[A-Z0-9_]+$/.test(value) && value !== "QUEST_EXEC_NONE") result.exec.add(value);
    } else if (Array.isArray(value)) {
        for (const child of value) collectQuestTokens(child, result);
    } else if (value && typeof value === "object") {
        for (const child of Object.values(value)) collectQuestTokens(child, result);
    }
    return result;
}

function liveAcceptConditions(row) {
    return (row?.acceptCond ?? []).filter((entry) => entry?.type && entry.type !== "QUEST_COND_NONE");
}

function isSceneDependent(contentTypes) {
    return [...contentTypes].some((type) =>
        /(ENTER_REGION|LEAVE_REGION|TRIGGER|GADGET|MONSTER|GROUP|SCENE|PLATFORM|DUNGEON)/.test(type));
}

function implementedQuestHandlers() {
    const questRoot = `${serverRoot}/src/main/java/emu/grasscutter/game/quest`;
    const result = { cond: new Set(), content: new Set(), exec: new Set() };
    for (const kind of ["conditions", "content", "exec"]) {
        for (const file of walkFiles(`${questRoot}/${kind}`, (f) => f.endsWith(".java"))) {
            const text = fs.readFileSync(file, "utf8");
            const regex = /QUEST_(COND|CONTENT|EXEC)_[A-Z0-9_]+/g;
            for (const token of text.match(regex) ?? []) {
                if (token.startsWith("QUEST_COND_")) result.cond.add(token);
                else if (token.startsWith("QUEST_CONTENT_")) result.content.add(token);
                else if (token.startsWith("QUEST_EXEC_")) result.exec.add(token);
            }
        }
    }
    return result;
}

function handlerCoverage(expected, implemented) {
    const all = [...expected].sort();
    const missing = all.filter((token) => !implemented.has(token));
    if (!all.length) return { label: "N/A (no referenced types)", missing };
    if (!missing.length) return { label: `ALL (${all.length}/${all.length})`, missing };
    return { label: `PARTIAL (${all.length - missing.length}/${all.length})`, missing };
}

function textValue(textMap, hash) {
    if (!hash) return "";
    return textMap[String(hash)] ?? "";
}

function hashCoverage(hashes, textMap) {
    const relevant = [...new Set(hashes.filter((hash) => Number(hash) !== 0).map(String))];
    if (!relevant.length) return { label: "N/A", found: 0, total: 0 };
    const found = relevant.filter((hash) => Object.hasOwn(textMap, hash)).length;
    return {
        label: found === relevant.length ? `YES (${found}/${relevant.length})` : found ? `PARTIAL (${found}/${relevant.length})` : `NO (0/${relevant.length})`,
        found,
        total: relevant.length,
    };
}

function csvCell(value) {
    const text = Array.isArray(value) ? value.join(" ") : String(value ?? "");
    return /[",\r\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
}

function shortIds(ids) {
    return ids.length ? ids.join(" ") : "-";
}

const liveMain = readJson(`${liveRoot}/ExcelBinOutput/MainQuestExcelConfigData.json`);
const sourceMain = readJson(`${sourceRoot}/ExcelBinOutput/MainQuestExcelConfigData.json`);
const stagedSnez = readJsonIfPresent(`${serverRoot}/staging/snezhnaya_mainquest_staging.json`, []);
const liveQuest = readJson(`${liveRoot}/ExcelBinOutput/QuestExcelConfigData.json`);
const sourceQuestExcel = readJson(`${sourceRoot}/ExcelBinOutput/QuestExcelConfigData.json`);
const liveTalk = readJson(`${liveRoot}/ExcelBinOutput/TalkExcelConfigData.json`);
const sourceTalk = [
    ...readJsonIfPresent(`${sourceRoot}/ExcelBinOutput/TalkExcelConfigData_0.json`, []),
    ...readJsonIfPresent(`${sourceRoot}/ExcelBinOutput/TalkExcelConfigData_1.json`, []),
];
const liveTextMap = readJson(`${liveRoot}/TextMap/TextMapEN.json`);
const sourceTextMap = readJson(`${sourceRoot}/TextMap/TextMapEN.json`);

const liveMainById = new Map(liveMain.map((row) => [row.id, row]));
const sourceMainById = new Map(sourceMain.map((row) => [row.id, row]));
const stagedSnezById = new Map(stagedSnez.map((row) => [row.id, row]));
const liveQuestByMain = groupBy(liveQuest, (row) => row.mainId);
const sourceQuestExcelByMain = groupBy(sourceQuestExcel, (row) => row.mainId);
const liveTalkByMain = groupBy(liveTalk, (row) => row.questId);
const sourceTalkByMain = groupBy(sourceTalk, (row) => row.questId);
const handlers = implementedQuestHandlers();

// The authoritative inventory is every MainQuest record in the requested numeric ranges
// from the readable 7.0 dataset. Live/staged-only records are included as a defensive union.
const candidateIds = [...new Set([
    ...sourceMain.filter((row) => regionFor(row.id)).map((row) => row.id),
    ...liveMain.filter((row) => regionFor(row.id)).map((row) => row.id),
    ...stagedSnez.filter((row) => regionFor(row.id)).map((row) => row.id),
])].sort((a, b) => a - b);
const candidateSet = new Set(candidateIds);

// Index dialogue/config assets by direct numeric evidence in their path.
const dialogueByMain = new Map();
const dialogueFiles = walkFiles(`${sourceRoot}/BinOutput/InterAction/QuestDialogue`, (f) => f.endsWith(".json"));
for (const file of dialogueFiles) {
    const numbers = (file.match(/\d{4,10}/g) ?? []).map(Number);
    const matched = new Set();
    for (const number of numbers) {
        for (const candidate of [number, Math.floor(number / 100), Math.floor(number / 10000)]) {
            if (candidateSet.has(candidate)) matched.add(candidate);
        }
    }
    for (const id of matched) {
        if (!dialogueByMain.has(id)) dialogueByMain.set(id, []);
        dialogueByMain.get(id).push(file);
    }
}

function questLuaIds(root) {
    const ids = new Set();
    const share = `${root}/Quest/Share`;
    for (const file of walkFiles(share, (f) => f.endsWith("ShareConfig.lua"))) {
        const match = path.basename(file).match(/^Q(\d+)ShareConfig\.lua$/);
        if (match) ids.add(Number(match[1]));
    }
    return ids;
}

const liveQuestLuaIds = questLuaIds(`${liveRoot}/Scripts`);
const externalQuestLuaIds = questLuaIds(externalScriptsRoot);

// Determine all known subquest IDs before scanning scene scripts once.
const knownSubIdsByMain = new Map();
const allKnownSubIds = new Set();
for (const id of candidateIds) {
    const source = sourceSubquests(id).rows.map(subIdOf).filter(Boolean);
    const liveRows = (liveQuestByMain.get(id) ?? []).map(subIdOf).filter(Boolean);
    const liveBodyRows = liveQuestBody(id).rows.map(subIdOf).filter(Boolean);
    const ids = [...new Set([...source, ...liveRows, ...liveBodyRows])].sort((a, b) => a - b);
    knownSubIdsByMain.set(id, ids);
    for (const subId of ids) allKnownSubIds.add(subId);
}

function sceneReferences(root) {
    const refs = new Map();
    for (const file of walkFiles(`${root}/Scene`, (f) => f.endsWith(".lua"))) {
        const text = fs.readFileSync(file, "utf8");
        const seen = new Set();
        const lines = text.split(/\r?\n/);
        for (let i = 0; i < lines.length; i++) {
            // Numeric config IDs frequently collide with quest IDs. Count an occurrence only
            // when its line or an adjacent line explicitly identifies quest logic.
            const context = lines.slice(Math.max(0, i - 1), i + 2).join(" ");
            if (!/(quest|QUEST)/.test(context)) continue;
            for (const token of lines[i].match(/\b\d{5,8}\b/g) ?? []) {
                const id = Number(token);
                if (allKnownSubIds.has(id)) seen.add(id);
            }
        }
        for (const id of seen) {
            if (!refs.has(id)) refs.set(id, []);
            refs.get(id).push(file);
        }
    }
    return refs;
}

const liveSceneRefs = sceneReferences(`${liveRoot}/Scripts`);
const externalSceneRefs = sceneReferences(externalScriptsRoot);

const rows = [];
for (const id of candidateIds) {
    const region = regionFor(id);
    const liveMainRow = liveMainById.get(id);
    const sourceMainRow = sourceMainById.get(id) ?? stagedSnezById.get(id);
    const metadata = liveMainRow ?? sourceMainRow ?? {};
    const liveRows = [...(liveQuestByMain.get(id) ?? [])].sort((a, b) => orderOf(a) - orderOf(b));
    const sourceExcelRows = sourceQuestExcelByMain.get(id) ?? [];
    const liveBody = liveQuestBody(id);
    const sourceBody = sourceSubquests(id);
    const liveSubIds = [...new Set(liveRows.map(subIdOf).filter(Boolean))].sort((a, b) => a - b);
    const liveBodySubIds = [...new Set(liveBody.rows.map(subIdOf).filter(Boolean))].sort((a, b) => a - b);
    const sourceSubIds = [...new Set(sourceBody.rows.map(subIdOf).filter(Boolean))].sort((a, b) => a - b);
    const knownSubIds = knownSubIdsByMain.get(id) ?? [];
    const sourceCompleteInLive = sourceSubIds.length > 0 && sourceSubIds.every((subId) => liveSubIds.includes(subId));
    const liveBodyComplete = liveSubIds.length > 0 && liveSubIds.every((subId) => liveBodySubIds.includes(subId));

    const acceptanceCount = liveRows.filter((row) => liveAcceptConditions(row).length > 0).length;
    const firstOrder = liveRows.length ? Math.min(...liveRows.map(orderOf)) : null;
    const firstRows = firstOrder == null ? [] : liveRows.filter((row) => orderOf(row) === firstOrder);
    const naturalStart = firstRows.some((row) => liveAcceptConditions(row).length > 0);

    const tokenSource = sourceBody.body ?? null;
    const expectedTokens = collectQuestTokens(tokenSource ?? liveRows);
    const liveTokens = collectQuestTokens(liveRows);
    const condCoverage = handlerCoverage(expectedTokens.cond, handlers.cond);
    const contentCoverage = handlerCoverage(expectedTokens.content, handlers.content);
    const execCoverage = handlerCoverage(expectedTokens.exec, handlers.exec);

    const liveTalkRows = liveTalkByMain.get(id) ?? [];
    const sourceTalkRows = sourceTalkByMain.get(id) ?? [];
    const sourceDialogue = dialogueByMain.get(id) ?? [];
    const talkRequired = expectedTokens.content.has("QUEST_CONTENT_COMPLETE_TALK") || sourceTalkRows.length > 0;
    const talkComplete = !talkRequired || (liveTalkRows.length > 0 && liveTalkRows.length >= sourceTalkRows.length);

    const liveTitleHash = liveMainRow?.titleTextMapHash ?? 0;
    const sourceTitleHash = sourceMainRow?.titleTextMapHash ?? 0;
    const liveTitle = textValue(liveTextMap, liveTitleHash);
    const sourceTitle = textValue(sourceTextMap, sourceTitleHash);
    const title = liveTitle || sourceTitle || "";
    const liveTextCoverage = hashCoverage([liveTitleHash, ...liveRows.map(descHashOf)], liveTextMap);
    const sourceTextCoverage = hashCoverage([sourceTitleHash, ...sourceBody.rows.map(descHashOf)], sourceTextMap);

    const liveSceneFiles = [...new Set(knownSubIds.flatMap((subId) => liveSceneRefs.get(subId) ?? []))];
    const externalSceneFiles = [...new Set(knownSubIds.flatMap((subId) => externalSceneRefs.get(subId) ?? []))];
    const sceneNeeded = isSceneDependent(expectedTokens.content);
    const liveLua = liveQuestLuaIds.has(id);
    const externalLua = externalQuestLuaIds.has(id);

    const missing = [];
    if (!liveMainRow) missing.push("live MainQuestExcel record");
    if (!sourceBody.file) {
        missing.push("authoritative subquest IDs and BinOutput/Quest body");
        missing.push("QuestExcel rows including acceptCond, finishCond, and exec data");
    } else if (!liveRows.length) {
        missing.push(`all ${sourceSubIds.length} live QuestExcel rows`);
        missing.push("authoritative acceptCond and beginExec/start data (omitted by readable 7.0 body export)");
        missing.push("converted live BinOutput/Quest body");
    } else {
        const absent = sourceSubIds.filter((subId) => !liveSubIds.includes(subId));
        if (absent.length) missing.push(`QuestExcel rows for subquests ${absent.join(" ")}`);
        if (!liveBodyComplete) missing.push("matching live BinOutput/Quest subquest body");
        if (!naturalStart) missing.push("natural first-subquest acceptance/start condition (manual start is still possible)");
        if (acceptanceCount < liveRows.length) missing.push(`acceptCond on ${liveRows.length - acceptanceCount}/${liveRows.length} live subquest rows`);
    }
    if (talkRequired && !talkComplete) missing.push(`live Talk rows (${liveTalkRows.length}/${sourceTalkRows.length || "required"})`);
    if (liveTitleHash && !liveTitle) missing.push("live title TextMap entry");
    if (condCoverage.missing.length) missing.push(`condition handlers: ${condCoverage.missing.join(" ")}`);
    if (contentCoverage.missing.length) missing.push(`content handlers: ${contentCoverage.missing.join(" ")}`);
    if (execCoverage.missing.length) missing.push(`exec handlers: ${execCoverage.missing.join(" ")}`);
    if (sceneNeeded && !liveSceneFiles.length) missing.push("directly matching live scene/group script references for scene-driven conditions");

    let classification;
    let canRun;
    const dataComplete = !!liveMainRow && liveRows.length > 0 && liveBodyComplete && (!sourceSubIds.length || sourceCompleteInLive);
    if (!dataComplete) {
        classification = "BLOCKED_BY_MISSING_DATA";
        canRun = "NO";
    } else if (condCoverage.missing.length || contentCoverage.missing.length || execCoverage.missing.length) {
        classification = "BLOCKED_BY_SERVER_FEATURE";
        canRun = "NO";
    } else if (sceneNeeded && !liveSceneFiles.length) {
        classification = "BLOCKED_BY_SCENE";
        canRun = "NO";
    } else if (!talkComplete) {
        classification = "BLOCKED_BY_MISSING_DATA";
        canRun = "NO";
    } else if (!naturalStart) {
        classification = "PARTIAL";
        canRun = "LIMITED — manual start only";
    } else {
        classification = "READY";
        canRun = "YES";
    }

    rows.push({
        region,
        main_quest_id: id,
        title,
        subquest_ids_present_live: shortIds(liveSubIds),
        subquest_ids_present_readable_source: shortIds(sourceSubIds),
        quest_excel_present: liveRows.length ? `YES (${liveRows.length} rows)` : "NO",
        quest_excel_coverage: sourceSubIds.length ? `${liveSubIds.filter((subId) => sourceSubIds.includes(subId)).length}/${sourceSubIds.length}` : `${liveSubIds.length}/unknown`,
        acceptance_conditions_present: liveRows.length ? `${acceptanceCount}/${liveRows.length} live rows` : "NO (no live rows)",
        start_conditions_present: naturalStart ? "YES" : "NO",
        exec_handlers_present: execCoverage.label,
        talk_data_present: liveTalkRows.length ? `YES live=${liveTalkRows.length} source=${sourceTalkRows.length}` : sourceTalkRows.length ? `NO live; source=${sourceTalkRows.length}` : "NO / not declared",
        dialogue_assets_readable_source: sourceDialogue.length,
        textmap_present: `live=${liveTextCoverage.label}; source=${sourceTextCoverage.label}`,
        lua_present: liveLua ? "YES live" : externalLua ? "NO live; YES external" : "NO",
        scene_group_scripts_present: liveSceneFiles.length ? `YES live=${liveSceneFiles.length}` : externalSceneFiles.length ? `NO live; external refs=${externalSceneFiles.length}` : "NO direct quest-ID references",
        can_lunagc_run_it_now: canRun,
        classification,
        referenced_condition_types: [...expectedTokens.cond].sort().join(" ") || "-",
        referenced_content_types: [...expectedTokens.content].sort().join(" ") || "-",
        referenced_exec_types: [...expectedTokens.exec].sort().join(" ") || "-",
        missing_exec_handlers: execCoverage.missing.join(" ") || "-",
        missing_condition_handlers: condCoverage.missing.join(" ") || "-",
        missing_content_handlers: contentCoverage.missing.join(" ") || "-",
        source_mainquest_present: sourceMainRow ? "YES" : "NO",
        live_mainquest_present: liveMainRow ? "YES" : "NO",
        source_quest_body_present: sourceBody.file ? "YES" : "NO",
        source_questexcel_rows: sourceExcelRows.length,
        source_talk_rows: sourceTalkRows.length,
        source_dialogue_files: sourceDialogue.length,
        live_scene_files: liveSceneFiles.map((f) => path.relative(liveRoot, f).replaceAll("\\", "/")).join(" ") || "-",
        external_scene_files: externalSceneFiles.map((f) => path.relative(externalScriptsRoot, f).replaceAll("\\", "/")).join(" ") || "-",
        exactly_what_is_missing: missing.length ? missing.join("; ") : "nothing identified by static data audit",
    });
}

const columns = Object.keys(rows[0]);
const csv = [columns.join(","), ...rows.map((row) => columns.map((column) => csvCell(row[column])).join(","))].join("\r\n") + "\r\n";
const csvPath = `${reportsRoot}/regional_quest_readiness_audit.csv`;
const jsonPath = `${reportsRoot}/regional_quest_readiness_audit.json`;
const mdPath = `${reportsRoot}/regional_quest_readiness_audit.md`;
fs.writeFileSync(csvPath, csv);
fs.writeFileSync(jsonPath, JSON.stringify(rows, null, 2) + "\n");

const counts = {};
for (const row of rows) {
    counts[row.region] ??= {};
    counts[row.region][row.classification] = (counts[row.region][row.classification] ?? 0) + 1;
}

const markdown = [
    "# Nod-Krai and Snezhnaya quest readiness audit",
    "",
    `Generated from live LunaGC resources and the readable animegamedata2-main dataset. Total MainQuest records: **${rows.length}**.`,
    "",
    "## Scope and interpretation",
    "",
    "- Nod-Krai ranges: MainQuest 6000–6099 and 76000–76999.",
    "- Snezhnaya ranges: MainQuest 7000–7999 and 77000–77999.",
    "- `QuestExcel present` means rows exist in the live LunaGC `QuestExcelConfigData.json`.",
    "- `Start conditions` means the first-order live subquest has a non-empty `acceptCond`. LunaGC's control path can force-start a first subquest even when this is absent, so those rows are classified PARTIAL rather than READY.",
    "- The readable 7.0 Nod-Krai BinOutput bodies systematically omit authoritative `acceptCond` and `beginExec` data, proven by cross-version records where the live named data has values and the exported counterpart does not. Empty exported arrays are therefore not treated as proof that the official quest had no conditions.",
    "- Quest Share Lua is reported separately. Its absence is not automatically treated as a blocker because LunaGC uses it for rewind/teleport data and not every quest requires it.",
    "- Scene/group presence is limited to exact known subquest-ID references in Lua. No dependency is invented when no ID mapping exists.",
    "",
    "## Classification totals",
    "",
    "| Region | READY | PARTIAL | MISSING DATA | LUA | SCENE | SERVER FEATURE | Total |",
    "|---|---:|---:|---:|---:|---:|---:|---:|",
    ...Object.entries(counts).map(([region, value]) => `| ${region} | ${value.READY ?? 0} | ${value.PARTIAL ?? 0} | ${value.BLOCKED_BY_MISSING_DATA ?? 0} | ${value.BLOCKED_BY_LUA ?? 0} | ${value.BLOCKED_BY_SCENE ?? 0} | ${value.BLOCKED_BY_SERVER_FEATURE ?? 0} | ${Object.values(value).reduce((a, b) => a + b, 0)} |`),
    "",
    "## Per-quest audit",
    "",
    "The CSV and JSON files contain full subquest lists, handler names, source counts, and exact missing dependencies. This table retains every requested field in compact form.",
    "",
    "| Region | Main | Title | Subquests live/source | QuestExcel | Accept | Start | Exec | Talk | TextMap | Lua | Scene/group | Run now | Classification | Exactly missing |",
    "|---|---:|---|---|---|---|---|---|---|---|---|---|---|---|---|",
    ...rows.map((row) => {
        const safe = (value) => String(value).replaceAll("|", "\\|").replaceAll("\n", " ");
        return `| ${safe(row.region)} | ${row.main_quest_id} | ${safe(row.title || "—")} | ${safe(row.subquest_ids_present_live)}/${safe(row.subquest_ids_present_readable_source)} | ${safe(row.quest_excel_present)} | ${safe(row.acceptance_conditions_present)} | ${safe(row.start_conditions_present)} | ${safe(row.exec_handlers_present)} | ${safe(row.talk_data_present)} | ${safe(row.textmap_present)} | ${safe(row.lua_present)} | ${safe(row.scene_group_scripts_present)} | ${safe(row.can_lunagc_run_it_now)} | ${safe(row.classification)} | ${safe(row.exactly_what_is_missing)} |`;
    }),
    "",
].join("\n");
fs.writeFileSync(mdPath, markdown);

console.log(JSON.stringify({ rows: rows.length, counts, csvPath, jsonPath, mdPath }, null, 2));
