// What update.json says of a release (docs/CONCEPT.md, "Обновление"): pure functions, tested in test/update.test.ts.

export const LANGUAGES = ["en", "ru", "es", "pt", "uk", "kk"];
const LINE_MOST = 120;

export interface Asset { name: string; size: number; digest?: string | null; browser_download_url: string }
export interface Release { tag_name: string; draft: boolean; published_at: string | null; assets: Asset[] }

/** The last release that is not a trial: a tag like v0.9.0-beta is not offered. The mark of GitHub is not asked: up to v0.7.0 all had it. */
export const latest = (list: any[]): Release | undefined =>
  list.filter(r => !r.draft && r.published_at && /^v\d+(\.\d+)+$/.test(r.tag_name)).sort((a, b) => b.published_at.localeCompare(a.published_at))[0];

/** What is wrong with docs/releases/<tag>.json; empty: nothing. */
export const checkNews = (news: any): string[] => LANGUAGES.flatMap(l => {
  const lines = news?.[l];
  if (!Array.isArray(lines) || lines.length < 3 || lines.length > 5) return [`${l}: 3 to 5 lines are expected`];
  return lines.filter(s => typeof s !== "string" || !s.trim() || s.length > LINE_MOST).map(s => `${l}: a line is empty or longer than ${LINE_MOST}: ${s}`);
});

export function describe(release: Release, sums: string, news: any) {
  const version = release.tag_name.slice(1);
  const sumOf = new Map(sums.split("\n").map(l => l.trim().match(/^([0-9a-f]{64}) [ *](.+)$/)).filter(m => m !== null).map(m => [m[2], m[1]]));
  const one = (suffix: string) => {
    const name = new RegExp(`^SantaMonicaRadio-${version.replaceAll(".", "\\.")}-(\\d+)${suffix}\\.apk$`);
    const asset = release.assets.find(a => name.test(a.name));
    if (!asset) throw new Error(`no SantaMonicaRadio-${version}-<build>${suffix}.apk in ${release.tag_name}`);
    const sha256 = sumOf.get(asset.name);
    if (!sha256) throw new Error(`no sum of ${asset.name} in SHA256SUMS.txt`);
    if (asset.digest && asset.digest !== `sha256:${sha256}`) throw new Error(`the sum of ${asset.name} differs from the one of GitHub`);
    return { build: Number(asset.name.match(name)![1]), file: { url: asset.browser_download_url, size: asset.size, sha256 } };
  };
  const usual = one(""), oldPhones = one("-old-phones");
  if (usual.build !== oldPhones.build) throw new Error(`the build numbers differ: ${usual.build} and ${oldPhones.build}`);
  const wrong = checkNews(news);
  if (wrong.length) throw new Error(wrong.join("; "));
  return {
    schemaVersion: 1, version, versionCode: usual.build, date: release.published_at!.slice(0, 10),
    files: { usual: usual.file, oldPhones: oldPhones.file }, news: Object.fromEntries(LANGUAGES.map(l => [l, news[l]])),
  };
}
