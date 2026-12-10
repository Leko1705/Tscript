// Exports the test programs of the reference implementation (src/lang/tests/tests.ts)
// to one directory per test: main.tscript and expect.txt.
// usage: node --experimental-strip-types extract.mjs <tests.ts with stubbed imports> <output directory>
import fs from "fs";
import path from "path";
const [, , testsFile, outDir] = process.argv;
const { tests } = await import(path.resolve(testsFile));
let index = 0, written = 0;
for (const t of tests) {
  if (!t) continue;
  const i = index++;
  if (!Array.isArray(t.expectation)) continue; // canvas and turtle drawings compared with JavaScript
  const dir = path.join(outDir, String(i).padStart(3, "0"));
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(path.join(dir, "main.tscript"), t.code);
  const lines = ["name " + t.name.replace(/\n/g, " ")];
  if (t.input) lines.push("flag input");
  if (t.events) lines.push("flag events");
  for (const e of t.expectation) {
    if (typeof e === "string") lines.push("end " + e);
    else if (e.type === "print") lines.push("print " + JSON.stringify(e.message));
    else if (e.type === "error") lines.push("error " + (e.href || ""));
    else lines.push("other " + e.type);
  }
  fs.writeFileSync(path.join(dir, "expect.txt"), lines.join("\n") + "\n");
  written++;
}
console.log(written + " tests exported");
