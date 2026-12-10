import fs from "node:fs";
import path from "node:path";

const workspace = "C:/Users/Angel/Downloads/genshin 7.0";
const serverRoot = `${workspace}/LunaGC_7.0.0-latest/LunaGC_7.0.0-latest`;
const resources = `${serverRoot}/resources`;
const externalScripts = "C:/Users/Angel/Downloads/LunaGC-Scripts/Scripts";
const reportRoot = `${serverRoot}/reports`;

// Easiest-to-hardest order based on the first proven post-force-start blocker and
// the number of additional live dependencies. This is not a guessed official order.
const rankedIds = [
    76135,
    76025,
    76040,
    76137,
    76102,
    76175,
    76092,
    76500,
    76655,
    76657,
    76658,
    76660,
    76659,
    76507,
    76112,
    76654,
    76106,
    76107,
];

const readJson = (file) => JSON.parse(fs.readFileSync(file, "utf8"));

function walk(root, suffix) {
    if (!fs.existsSync(root)) return [];
    const result = [];
    const stack = [root];
    while (stack.length) {
        const current = stack.pop();
        for (const entry of fs.readdirSync(current, { withFileTypes: true })) {
            const full = path.join(current, entry.name);
            if (entry.isDirectory()) stack.push(full);
            else if (!suffix || full.endsWith(suffix)) result.push(full);
        }
    }
    return result;
}

function relevantEntries(entries, noneType) {
    return (entries ?? []).filter((entry) => entry?.type && entry.type !== noneType);
}

function formatEntry(entry) {
    const pieces = [`${entry.type}`];
    if (entry.param) pieces.push(`param=${JSON.stringify(entry.param)}`);
    if (entry.param_str) pieces.push(`param_str=${JSON.stringify(entry.param_str)}`);
    if (entry.count) pieces.push(`count=${entry.count}`);
    return pieces.join(" ");
}

function markdownList(entries, noneType) {
    const filtered = relevantEntries(entries, noneType);
    return filtered.length ? filtered.map((entry) => `  - \`${formatEntry(entry)}\``).join("\n") : "  - `[]`";
}

function handlerSets() {
    const questRoot = `${serverRoot}/src/main/java/emu/grasscutter/game/quest`;
    const talkRoot = `${serverRoot}/src/main/java/emu/grasscutter/game/talk/exec`;
    const sets = { cond: new Set(), content: new Set(), exec: new Set(), talkExec: new Set() };
    for (const [directory, set] of [
        [`${questRoot}/conditions`, sets.cond],
        [`${questRoot}/content`, sets.content],
        [`${questRoot}/exec`, sets.exec],
        [talkRoot, sets.talkExec],
    ]) {
        for (const file of walk(directory, ".java")) {
            const text = fs.readFileSync(file, "utf8");
            for (const token of text.match(/(?:QUEST_(?:COND|CONTENT|EXEC)|TALK_EXEC)_[A-Z0-9_]+/g) ?? []) {
                if (!token.endsWith("_NONE")) set.add(token);
            }
        }
    }
    return sets;
}

function coverage(types, implemented) {
    const expected = [...new Set(types)].sort();
    const missing = expected.filter((type) => !implemented.has(type));
    return { expected, missing, label: expected.length ? (missing.length ? `PARTIAL ${expected.length - missing.length}/${expected.length}` : `ALL ${expected.length}/${expected.length}`) : "N/A" };
}

function collectNpcDeclarations(root) {
    const result = new Map();
    for (const file of walk(`${root}/Scene`, ".lua")) {
        const text = fs.readFileSync(file, "utf8");
        const regex = /\bnpc_id\s*=\s*(\d+)\b/g;
        for (const match of text.matchAll(regex)) {
            const id = Number(match[1]);
            if (!result.has(id)) result.set(id, []);
            result.get(id).push(file);
        }
    }
    return result;
}

function groupSuiteRefs(row) {
    const refs = [];
    for (const exec of relevantEntries(row.finishExec, "QUEST_EXEC_NONE")) {
        if (exec.type !== "QUEST_EXEC_REFRESH_GROUP_SUITE") continue;
        const sceneId = Number(exec.param?.[0]);
        for (const part of String(exec.param?.[1] ?? "").split(";")) {
            const [groupId, suiteId] = part.split(",").map(Number);
            if (sceneId && groupId && suiteId) refs.push({ sceneId, groupId, suiteId });
        }
    }
    return refs;
}

const mainQuestRows = readJson(`${resources}/ExcelBinOutput/MainQuestExcelConfigData.json`);
const questRows = readJson(`${resources}/ExcelBinOutput/QuestExcelConfigData.json`);
const talks = readJson(`${resources}/ExcelBinOutput/TalkExcelConfigData.json`);
const textMap = readJson(`${resources}/TextMap/TextMapEN.json`);
const sceneTags = readJson(`${resources}/ExcelBinOutput/SceneTagConfigData.json`);
const materials = readJson(`${resources}/ExcelBinOutput/MaterialExcelConfigData.json`);
const handlers = handlerSets();
const liveNpcs = collectNpcDeclarations(`${resources}/Scripts`);
const externalNpcs = collectNpcDeclarations(externalScripts);

const mainById = new Map(mainQuestRows.map((row) => [row.id, row]));
const talkById = new Map(talks.map((row) => [row.id, row]));
const sceneTagIds = new Set(sceneTags.map((row) => row.id));
const materialIds = new Set(materials.map((row) => row.id ?? row.materialId));

const audits = [];

for (let rank = 0; rank < rankedIds.length; rank++) {
    const mainId = rankedIds[rank];
    const main = mainById.get(mainId) ?? {};
    const liveRows = questRows.filter((row) => row.mainId === mainId).sort((a, b) => a.order - b.order);
    const associatedTalks = talks.filter((talk) => talk.questId === mainId).sort((a, b) => a.id - b.id);
    const directTalkIds = [...new Set(liveRows.flatMap((row) => relevantEntries(row.finishCond, "QUEST_CONTENT_NONE")
        .filter((entry) => entry.type === "QUEST_CONTENT_COMPLETE_TALK")
        .map((entry) => Number(entry.param?.[0]))
        .filter(Boolean)))];
    const graphTalkIds = [...new Set(associatedTalks.flatMap((talk) => [talk.id, ...(talk.nextTalks ?? [])]))].sort((a, b) => a - b);
    const missingDirectTalks = directTalkIds.filter((id) => !talkById.has(id));
    const missingGraphTalks = graphTalkIds.filter((id) => !talkById.has(id));

    const condTypes = associatedTalks.flatMap((talk) => relevantEntries(talk.beginCond, "QUEST_COND_NONE").map((entry) => entry.type));
    const contentTypes = liveRows.flatMap((row) => [
        ...relevantEntries(row.finishCond, "QUEST_CONTENT_NONE"),
        ...relevantEntries(row.failCond, "QUEST_CONTENT_NONE"),
    ].map((entry) => entry.type));
    const execTypes = liveRows.flatMap((row) => [
        ...relevantEntries(row.beginExec, "QUEST_EXEC_NONE"),
        ...relevantEntries(row.finishExec, "QUEST_EXEC_NONE"),
        ...relevantEntries(row.failExec, "QUEST_EXEC_NONE"),
    ].map((entry) => entry.type));
    const talkExecTypes = associatedTalks.flatMap((talk) => relevantEntries(talk.finishExec, "TALK_EXEC_NONE").map((entry) => entry.type));
    const handlerCoverage = {
        conditions: coverage(condTypes, handlers.cond),
        content: coverage(contentTypes, handlers.content),
        exec: coverage(execTypes, handlers.exec),
        talkExec: coverage(talkExecTypes, handlers.talkExec),
    };

    const npcIds = [...new Set(associatedTalks.flatMap((talk) => talk.npcId ?? []))].sort((a, b) => a - b);
    const npcEvidence = npcIds.map((npcId) => ({
        npcId,
        liveSceneFiles: (liveNpcs.get(npcId) ?? []).map((file) => path.relative(resources, file).replaceAll("\\", "/")),
        externalSceneFiles: (externalNpcs.get(npcId) ?? []).map((file) => path.relative(externalScripts, file).replaceAll("\\", "/")),
    }));
    const anyNpcSpawn = npcEvidence.some((entry) => entry.liveSceneFiles.length > 0);

    const suites = liveRows.flatMap(groupSuiteRefs).map((entry) => {
        const livePath = `${resources}/Scripts/Scene/${entry.sceneId}/scene${entry.sceneId}_group${entry.groupId}.lua`;
        const externalPath = `${externalScripts}/Scene/${entry.sceneId}/scene${entry.sceneId}_group${entry.groupId}.lua`;
        return { ...entry, livePresent: fs.existsSync(livePath), externalPresent: fs.existsSync(externalPath) };
    });

    const selfFinishPlot = liveRows.some((row) => relevantEntries(row.finishCond, "QUEST_CONTENT_NONE")
        .some((entry) => entry.type === "QUEST_CONTENT_FINISH_PLOT" && Number(entry.param?.[0]) === row.subId));
    const usesCompleteTalk = directTalkIds.length > 0;
    const usesGameTime = contentTypes.includes("QUEST_CONTENT_GAME_TIME_TICK");
    const allHandlersPresent = Object.values(handlerCoverage).every((entry) => entry.missing.length === 0);
    const naturalEntryMissing = liveRows.every((row) => relevantEntries(row.acceptCond, "QUEST_COND_NONE").length === 0);

    let blocker;
    let firstStop;
    let repairSummary;
    if (missingDirectTalks.length || missingGraphTalks.length) {
        blocker = "TALK";
        firstStop = `After force-start, Talk graph lookup fails at missing Talk IDs ${[...missingDirectTalks, ...missingGraphTalks].join(" ")}.`;
        repairSummary = "Restore the missing Talk rows, then re-audit NPC and handler dependencies.";
    } else if (!allHandlersPresent) {
        blocker = "SERVER_HANDLER";
        const missing = Object.values(handlerCoverage).flatMap((entry) => entry.missing);
        firstStop = `After force-start, the first referenced unimplemented handler is ${missing[0]}.`;
        repairSummary = `Implement only the evidenced handler(s): ${missing.join(" ")}.`;
    } else if (selfFinishPlot) {
        blocker = "SERVER_HANDLER";
        firstStop = "After force-start, the sole subquest waits on FINISH_PLOT for its own ID. LunaGC emits FINISH_PLOT only from GameQuest.finish(), so the condition cannot cause its own first completion.";
        repairSummary = "Provide an evidenced non-circular FINISH_PLOT ingress/semantics; do not replace the condition with guessed data.";
    } else if (usesCompleteTalk && !anyNpcSpawn) {
        blocker = "SCENE_SCRIPT";
        firstStop = `After force-start, the required Talk rows exist, but none of their NPC IDs (${npcIds.join(" ")}) has a live or external scene-Lua npc_id declaration, so normal interaction cannot begin.`;
        repairSummary = "Restore the authoritative NPC/group scene scripts and positions; the Talk records themselves do not need fabrication.";
    } else if (usesGameTime) {
        blocker = "NONE_PROVEN";
        firstStop = "No post-force-start stop is proven: World and login paths emit GAME_TIME_TICK, and the registered handler can satisfy the two-day, 00:00–24:00 condition.";
        repairSummary = "Only authoritative natural acceptance/start data is missing from the current row.";
    } else {
        blocker = "NONE_PROVEN";
        firstStop = "No post-force-start stop is proven by the live data and registered handlers.";
        repairSummary = "Restore authoritative natural acceptance/start data and verify in game.";
    }

    const sideEffects = [];
    for (const row of liveRows) {
        for (const exec of relevantEntries(row.finishExec, "QUEST_EXEC_NONE")) {
            if (exec.type === "QUEST_EXEC_DEL_PACK_ITEM") {
                const itemId = Number(exec.param?.[0]);
                sideEffects.push(`item ${itemId} exists=${materialIds.has(itemId)}`);
            }
            if (exec.type === "QUEST_EXEC_DEL_SCENE_TAG") {
                const tagId = Number(exec.param?.[1]);
                sideEffects.push(`scene tag ${tagId} exists=${sceneTagIds.has(tagId)}`);
            }
        }
    }
    for (const suite of suites) {
        sideEffects.push(`scene ${suite.sceneId} group ${suite.groupId} suite ${suite.suiteId}: live=${suite.livePresent}, external=${suite.externalPresent}`);
    }

    audits.push({
        rank: rank + 1,
        mainQuestId: mainId,
        title: textMap[String(main.titleTextMapHash)] ?? "",
        naturalEntryBlocker: naturalEntryMissing ? "DATA — every live acceptCond is empty; only force-start is currently available" : "none proven",
        blocker,
        firstStop,
        repairSummary,
        questRows: liveRows,
        directTalkIds,
        graphTalkIds,
        talkRecords: associatedTalks.map((talk) => ({
            id: talk.id,
            exists: talkById.has(talk.id),
            initDialog: talk.initDialog,
            npcIds: talk.npcId ?? [],
            beginCond: relevantEntries(talk.beginCond, "QUEST_COND_NONE"),
            finishExec: relevantEntries(talk.finishExec, "TALK_EXEC_NONE"),
            nextTalks: talk.nextTalks ?? [],
            performCfg: talk.performCfg ?? "",
        })),
        missingDirectTalks,
        missingGraphTalks,
        handlerCoverage,
        npcEvidence,
        groupSuites: suites,
        sideEffects,
    });
}

const md = [
    "# Detailed audit of the 18 PARTIAL Nod-Krai MainQuest chains",
    "",
    "## Audit rule",
    "",
    "Every one of these chains has one live QuestExcel row and an empty `acceptCond`. Consequently, all 18 have a common **DATA** gap for natural acceptance. LunaGC's `startMainQuest` path force-starts the first-order subquest, so the per-quest blocker below is deliberately the first proven blocker *after that existing force-start path*. Without that distinction, all 18 would stop at the same missing acceptance data and the ranking would provide no useful runtime information.",
    "",
    "No missing condition or exec is reconstructed. Empty arrays are reported exactly as live.",
    "",
    "## Easiest-to-hardest ranking",
    "",
    "| Rank | MainQuest | Title | Post-start blocker | Why |",
    "|---:|---:|---|---|---|",
    ...audits.map((audit) => `| ${audit.rank} | ${audit.mainQuestId} | ${(audit.title || "—").replaceAll("|", "\\|")} | ${audit.blocker} | ${audit.firstStop.replaceAll("|", "\\|")} |`),
    "",
    "## Quest-by-quest evidence",
    "",
];

for (const audit of audits) {
    md.push(`### ${audit.rank}. MainQuest ${audit.mainQuestId}${audit.title ? ` — ${audit.title}` : ""}`, "");
    md.push(`- Natural entry: **${audit.naturalEntryBlocker}**`);
    md.push(`- Post-force-start blocker: **${audit.blocker}**`);
    md.push(`- First stop: ${audit.firstStop}`);
    md.push(`- Smallest evidence-safe repair: ${audit.repairSummary}`);
    if (audit.sideEffects.length) md.push(`- Secondary dependency checks: ${audit.sideEffects.join("; ")}`);
    md.push("");

    for (const row of audit.questRows) {
        md.push(`#### Live QuestExcel subquest ${row.subId}`, "");
        md.push(`- mainId=${row.mainId}, order=${row.order}, finishParent=${row.finishParent}, finishCondComb=${row.finishCondComb ?? "LOGIC_NONE (default)"}`);
        md.push("- acceptCond:", markdownList(row.acceptCond, "QUEST_COND_NONE"));
        md.push("- finishCond:", markdownList(row.finishCond, "QUEST_CONTENT_NONE"));
        md.push("- beginExec:", markdownList(row.beginExec, "QUEST_EXEC_NONE"));
        md.push("- finishExec:", markdownList(row.finishExec, "QUEST_EXEC_NONE"));
        md.push("");
    }

    md.push("#### Talk evidence", "");
    md.push(`- Talk IDs directly referenced by finishCond: ${audit.directTalkIds.length ? audit.directTalkIds.map((id) => `\`${id}\``).join(", ") : "none"}`);
    md.push(`- Talk IDs in the associated live Talk graph: ${audit.graphTalkIds.length ? audit.graphTalkIds.map((id) => `\`${id}\``).join(", ") : "none"}`);
    md.push(`- Missing direct/graph Talk records: ${[...audit.missingDirectTalks, ...audit.missingGraphTalks].length ? [...audit.missingDirectTalks, ...audit.missingGraphTalks].join(" ") : "none"}`);
    if (audit.talkRecords.length) {
        md.push("", "| Talk | Exists | NPC IDs | initDialog | beginCond | finishExec | nextTalks | performCfg | NPC scene declaration |", "|---:|---|---|---:|---|---|---|---|---|");
        for (const talk of audit.talkRecords) {
            const begin = talk.beginCond.length ? talk.beginCond.map(formatEntry).join("<br>") : "—";
            const finish = talk.finishExec.length ? talk.finishExec.map(formatEntry).join("<br>") : "—";
            const npcState = talk.npcIds.map((id) => {
                const evidence = audit.npcEvidence.find((entry) => entry.npcId === id);
                return `${id}:${evidence?.liveSceneFiles.length ? "live" : evidence?.externalSceneFiles.length ? "external" : "absent"}`;
            }).join(" ") || "—";
            md.push(`| ${talk.id} | ${talk.exists ? "yes" : "no"} | ${talk.npcIds.join(" ") || "—"} | ${talk.initDialog || 0} | ${begin.replaceAll("|", "\\|")} | ${finish.replaceAll("|", "\\|")} | ${talk.nextTalks.join(" ") || "—"} | ${(talk.performCfg || "—").replaceAll("|", "\\|")} | ${npcState} |`);
        }
    }
    md.push("");

    md.push("#### Required LunaGC handlers", "");
    for (const [label, entry] of Object.entries(audit.handlerCoverage)) {
        md.push(`- ${label}: **${entry.label}** — ${entry.expected.length ? entry.expected.map((type) => `\`${type}\``).join(", ") : "none"}${entry.missing.length ? `; missing ${entry.missing.join(" ")}` : ""}`);
    }
    md.push("");
}

const mdPath = `${reportRoot}/partial_18_quest_progression_audit.md`;
const jsonPath = `${reportRoot}/partial_18_quest_progression_audit.json`;
fs.writeFileSync(mdPath, md.join("\n") + "\n");
fs.writeFileSync(jsonPath, JSON.stringify(audits, null, 2) + "\n");

const counts = audits.reduce((result, audit) => {
    result[audit.blocker] = (result[audit.blocker] ?? 0) + 1;
    return result;
}, {});
console.log(JSON.stringify({ quests: audits.length, counts, mdPath, jsonPath }, null, 2));
