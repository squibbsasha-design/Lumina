import fs from "node:fs";

const server =
  "C:/Users/Angel/Downloads/genshin 7.0/LunaGC_7.0.0-latest/LunaGC_7.0.0-latest";
const livePath = `${server}/resources/ExcelBinOutput/QuestExcelConfigData.json`;
const stagedPath =
  `${server}/staging/quest-76135/QuestExcelConfigData.7613501.staging.json`;

const live = JSON.parse(fs.readFileSync(livePath, "utf8"));
const staged = JSON.parse(fs.readFileSync(stagedPath, "utf8"));

if (staged.subId !== 7613501 || staged.mainId !== 76135) {
  throw new Error("The staged row is not quest 7613501/main 76135.");
}
if (live.some((row) => row.subId === 7613501)) {
  throw new Error("Live QuestExcel already contains subquest 7613501.");
}

live.push(staged);
const serialized = JSON.stringify(live);
const roundTrip = JSON.parse(serialized);
const inserted = roundTrip.filter((row) => row.subId === 7613501);
if (inserted.length !== 1 || JSON.stringify(inserted[0]) !== JSON.stringify(staged)) {
  throw new Error("Round-trip validation of subquest 7613501 failed.");
}

fs.writeFileSync(livePath, serialized);
console.log(
  JSON.stringify({
    rowCount: roundTrip.length,
    insertedSubId: inserted[0].subId,
    mainId: inserted[0].mainId,
  }),
);
