import fs from "node:fs";

const server =
  "C:/Users/Angel/Downloads/genshin 7.0/LunaGC_7.0.0-latest/LunaGC_7.0.0-latest";
const anime =
  "C:/Users/Angel/Downloads/genshin 7.0 recources/animegamedata2-main";
const read = (file) => JSON.parse(fs.readFileSync(file, "utf8"));

const backup = read(
  `${server}/resources/ExcelBinOutput/QuestExcelConfigData.json.bak-beforerevert-20260828-115902`,
);
const live = read(`${server}/resources/ExcelBinOutput/QuestExcelConfigData.json`);
const mainExcel = read(`${server}/resources/ExcelBinOutput/MainQuestExcelConfigData.json`);
const talks = read(`${server}/resources/ExcelBinOutput/TalkExcelConfigData.json`);
const row = read(
  `${server}/staging/quest-76135/QuestExcelConfigData.7613501.staging.json`,
);
const parent = read(`${server}/staging/quest-76135/76135.json`);
const raw = read(`${anime}/BinOutput/Quest/76135.json`);

const mainSource = fs.readFileSync(
  `${server}/src/main/java/emu/grasscutter/data/binout/MainQuestData.java`,
  "utf8",
);
const questSource = fs.readFileSync(
  `${server}/src/main/java/emu/grasscutter/data/excels/quest/QuestData.java`,
  "utf8",
);
const enumSource = fs.readFileSync(
  `${server}/src/main/java/emu/grasscutter/game/quest/enums/QuestContent.java`,
  "utf8",
);
const contentHandler = fs.readFileSync(
  `${server}/src/main/java/emu/grasscutter/game/quest/content/ContentGameTimeTick.java`,
  "utf8",
);
const condEnum = fs.readFileSync(
  `${server}/src/main/java/emu/grasscutter/game/quest/enums/QuestCond.java`,
  "utf8",
);
const condHandler = fs.readFileSync(
  `${server}/src/main/java/emu/grasscutter/game/quest/conditions/ConditionStateEqual.java`,
  "utf8",
);
const questTypeSource = fs.readFileSync(
  `${server}/src/main/java/emu/grasscutter/game/quest/enums/QuestType.java`,
  "utf8",
);

const backupMatches = backup.filter((entry) => entry.subId === 7613501);
const talkRows = talks.filter((entry) => entry.id === 7610502);
const mainRow = mainExcel.find((entry) => entry.id === 76135);
const rawSub = raw.EBNBLBEIFFJ[0];
const stagedSub = parent.subQuests[0];
const rawTalk = raw.OJACLOOEAMG[0];
const stagedTalk = parent.talks[0];

const checks = {
  stagedRowExactlyMatchesSoleBackupRow:
    backupMatches.length === 1 && JSON.stringify(row) === JSON.stringify(backupMatches[0]),
  subIdIs7613501: row.subId === 7613501,
  mainRelationship:
    row.mainId === 76135 && parent.id === 76135 && mainRow?.id === 76135,
  liveDuplicateCountIsZero: live.filter((entry) => entry.subId === 7613501).length === 0,
  noOtherLiveRowsForMain76135: live.filter((entry) => entry.mainId === 76135).length === 0,
  requiredQuestArraysPresent: [
    "acceptCond",
    "finishCond",
    "failCond",
    "beginExec",
    "finishExec",
    "failExec",
  ].every((key) => Array.isArray(row[key])),
  gameTimeTickEnumExists: enumSource.includes("QUEST_CONTENT_GAME_TIME_TICK"),
  gameTimeTickHandlerRegistered: contentHandler.includes(
    "@QuestValueContent(QUEST_CONTENT_GAME_TIME_TICK)",
  ),
  acceptAndExecListsAreEmpty:
    row.acceptCond.length === 0 &&
    row.beginExec.length === 0 &&
    row.finishExec.length === 0 &&
    row.failExec.length === 0,
  talk7610502ExistsExactlyOnce: talkRows.length === 1,
  talkBelongsToMain76135: talkRows[0]?.questId === 76135,
  talkConditionEnumExists: condEnum.includes("QUEST_COND_STATE_EQUAL"),
  talkConditionHandlerRegistered: condHandler.includes(
    "@QuestValueCond(QUEST_COND_STATE_EQUAL)",
  ),
  parentTopFieldsSupportedByMainQuestData:
    ["id", "type", "subQuests", "talks"].every((key) =>
      Object.hasOwn(parent, key),
    ) &&
    mainSource.includes("private int id;") &&
    mainSource.includes("private QuestType type;") &&
    mainSource.includes("private SubQuestData[] subQuests;") &&
    mainSource.includes("private List<TalkData> talks;"),
  parentNestedFieldsSupportedByMainQuestData:
    mainSource.includes("private int subId;") &&
    mainSource.includes("private int order;") &&
    mainSource.includes("private boolean isMpBlock;") &&
    mainSource.includes("private boolean isRewind, finishParent;") &&
    mainSource.includes("private String heroTalk;"),
  parentMappingMatchesRaw:
    parent.id === raw.OIFGMOHKPOI && parent.type === raw.ALBFHGKNMLK,
  worldQuestTypeExists: questTypeSource.includes("WQ(7)"),
  subMappingMatchesRaw:
    parent.subQuests.length === raw.EBNBLBEIFFJ.length &&
    stagedSub.subId === rawSub.KCGAKLCHDCC &&
    stagedSub.order === rawSub.EMNMIOBCCLL &&
    stagedSub.isMpBlock === rawSub.KIKHAOGBFDM &&
    stagedSub.isRewind === rawSub.IEPNMBIKGGA &&
    stagedSub.finishParent === rawSub.OABMCAIEHJL,
  rawSubMainMatchesParent: rawSub.BJAAAKHKKKL === parent.id,
  talkMappingMatchesRaw:
    parent.talks.length === raw.OJACLOOEAMG.length &&
    stagedTalk.id === rawTalk.OIFGMOHKPOI &&
    stagedTalk.heroTalk === rawTalk.AEOMIJCCDNB,
  parentMatchesStagedQuestExcelRow:
    stagedSub.subId === row.subId &&
    stagedSub.order === row.order &&
    stagedSub.isMpBlock === row.isMpBlock &&
    stagedSub.isRewind === row.isRewind &&
    stagedSub.finishParent === row.finishParent,
  liveParentFileAbsent: !fs.existsSync(`${server}/resources/BinOutput/Quest/76135.json`),
  titleHashExcludedBecauseVersionsDiffer:
    raw.LKAHEACOLML !== mainRow?.titleTextMapHash &&
    !Object.hasOwn(parent, "titleTextMapHash"),
  conditionAliasesSupported:
    questSource.includes('alternate = {"type"}') &&
    questSource.includes('alternate = {"param"}') &&
    questSource.includes('alternate = {"param_str"}'),
};

console.log(JSON.stringify(checks, null, 2));
const failed = Object.entries(checks).filter(([, passed]) => !passed);
if (failed.length > 0) {
  console.error(`Validation failed: ${failed.map(([name]) => name).join(", ")}`);
  process.exit(1);
}
