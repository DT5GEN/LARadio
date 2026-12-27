import { test } from "node:test";
import assert from "node:assert/strict";
import { latest, describe, checkNews, LANGUAGES } from "../src/release.js";

const news = Object.fromEntries(LANGUAGES.map(l => [l, ["one", "two", "three"]]));
const sum = (c: string) => c.repeat(64);
const asset = (name: string, size = 100, digest?: string) => ({ name, size, digest, browser_download_url: `https://github.com/DT5GEN/LARadio/releases/download/v0.8.0/${name}` });
const release = (over: object = {}) => ({
  tag_name: "v0.8.0", draft: false, prerelease: true, published_at: "2026-12-30T10:00:00Z",
  assets: [asset("SantaMonicaRadio-0.8.0-900-old-phones.apk", 104), asset("SantaMonicaRadio-0.8.0-900.apk", 61), asset("SHA256SUMS.txt")], ...over,
});
const sums = `${sum("a")}  SantaMonicaRadio-0.8.0-900-old-phones.apk\n${sum("b")} *SantaMonicaRadio-0.8.0-900.apk\n`;

test("a trial with a hyphen in its tag is not offered, the mark of GitHub does not matter", () => {
  const list = [release({ tag_name: "v0.9.0-beta", published_at: "2027-01-01T00:00:00Z" }), release({ prerelease: false }), release({ tag_name: "v0.7.0", published_at: "2026-12-28T10:00:00Z" })];
  assert.equal(latest(list)?.tag_name, "v0.8.0");
});

test("the last release that is no draft, betas count", () => {
  const list = [release({ tag_name: "v0.9.0", draft: true, published_at: null }), release({ tag_name: "v0.7.0", published_at: "2026-12-28T10:00:00Z" }), release(), release({ tag_name: "other", published_at: "2027-01-01T00:00:00Z" })];
  assert.equal(latest(list)?.tag_name, "v0.8.0");
  assert.equal(latest([]), undefined);
});

test("what the app reads", () => {
  assert.deepEqual(describe(release(), sums, news), {
    schemaVersion: 1, version: "0.8.0", versionCode: 900, date: "2026-12-30",
    files: {
      usual: { url: asset("SantaMonicaRadio-0.8.0-900.apk").browser_download_url, size: 61, sha256: sum("b") },
      oldPhones: { url: asset("SantaMonicaRadio-0.8.0-900-old-phones.apk").browser_download_url, size: 104, sha256: sum("a") },
    },
    news,
  });
});

test("nothing is made of a release that lacks something", () => {
  assert.throws(() => describe(release({ assets: release().assets.slice(1) }), sums, news), /old-phones/);
  assert.throws(() => describe(release(), sums.split("\n")[0], news), /sum/);
  assert.throws(() => describe(release({ tag_name: "v0.8.1" }), sums, news), /0\.8\.1/);
  const other = [asset("SantaMonicaRadio-0.8.0-901-old-phones.apk"), ...release().assets.slice(1)];
  assert.throws(() => describe(release({ assets: other }), sums.replace("900-old", "901-old"), news), /build numbers/);
  const changed = [release().assets[0], asset("SantaMonicaRadio-0.8.0-900.apk", 61, `sha256:${sum("c")}`)];
  assert.throws(() => describe(release({ assets: changed }), sums, news), /differs/);
});

test("the news: three to five short lines in every language", () => {
  assert.deepEqual(checkNews(news), []);
  assert.match(checkNews({ ...news, kk: undefined }).join(), /kk/);
  assert.match(checkNews({ ...news, ru: ["one"] }).join(), /ru/);
  assert.match(checkNews({ ...news, es: ["a", "b", "x".repeat(121)] }).join(), /es/);
  assert.match(checkNews(null).join(), /en/);
});
