// Writes dist/update.json: the last release for the app to compare itself with. Usage: npm run update
// A publication replaces the whole site, so when it cannot be made, the one that is published now goes on.
// `npm run update -- --check v0.7.0` only checks docs/releases/v0.7.0.json (release.yml, before the build).
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
import { checkNews, describe, latest } from "./release.js";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const newsOf = (tag: string) => JSON.parse(readFileSync(join(root, "..", "docs", "releases", `${tag}.json`), "utf8"));

const check = process.argv.indexOf("--check");
if (check > 0) {
  const wrong = checkNews(newsOf(process.argv[check + 1]));
  for (const w of wrong) console.error(w);
  process.exit(wrong.length ? 1 : 0);
}

const API = "https://api.github.com/repos/DT5GEN/LARadio/releases?per_page=30";
const NOW = "https://dt5gen.github.io/LARadio/update.json";

/** The answer; a 404 at once, anything else that is wrong after three tries. */
async function get(url: string, headers: Record<string, string> = {}): Promise<Response> {
  let last: unknown;
  for (let i = 0; i < 3; i++) {
    if (i) await new Promise(r => setTimeout(r, 3000 * i));
    try {
      const r = await fetch(url, { headers, signal: AbortSignal.timeout(20000) });
      if (r.ok) return r;
      last = new Error(`${r.status} from ${url}`);
      if (r.status === 404) break;
    } catch (e) { last = e; }
  }
  throw last;
}

let text: string | null = null;
try {
  const token = process.env.GITHUB_TOKEN;
  const release = latest(await (await get(API, token ? { Authorization: `Bearer ${token}` } : {})).json() as any[]);
  if (!release) throw new Error("no release yet");
  const sums = release.assets.find(a => a.name === "SHA256SUMS.txt");
  if (!sums) throw new Error(`no SHA256SUMS.txt in ${release.tag_name}`);
  text = JSON.stringify(describe(release, await (await get(sums.browser_download_url)).text(), newsOf(release.tag_name)), null, 2);
  console.log(`update.json: ${release.tag_name}`);
} catch (e) {
  console.log(`::warning::update.json was not made: ${(e as Error).message}`);
  try {
    text = await (await get(NOW)).text();
    JSON.parse(text);
    console.log("update.json: the published one goes on");
  } catch (e) {
    text = null;
    console.log(`::warning::there is no published update.json either: ${(e as Error).message}`);
  }
}
if (text) {
  mkdirSync(join(root, "dist"), { recursive: true });
  writeFileSync(join(root, "dist", "update.json"), text);
}
