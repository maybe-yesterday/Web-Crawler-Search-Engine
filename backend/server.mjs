import crypto from "node:crypto";
import http from "node:http";
import fs from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 8080);
const DATA_DIR = process.env.CRAWLER_DATA_DIR || path.resolve(__dirname, "../engine/data/runs");
const DEFAULT_BASE = "https://courses.cs.washington.edu/courses/cse123/24au/";
const DEFAULT_MAX_DEPTH = 2;
const DEFAULT_MAX_PAGES = 80;
const USER_AGENT = "CrawlerSearchEngine/2.0";

const server = http.createServer(async (req, res) => {
  setCors(res);

  if (req.method === "OPTIONS") {
    res.writeHead(204);
    res.end();
    return;
  }

  try {
    const url = new URL(req.url, `http://${req.headers.host || "127.0.0.1"}`);

    if (req.method === "GET" && url.pathname === "/") {
      return json(res, 200, {
        status: "backend running",
        api: ["/api/health", "/api/runs", "/api/crawl", "/api/search"],
        dataDir: DATA_DIR
      });
    }

    if (req.method === "GET" && url.pathname === "/api/health") {
      return json(res, 200, { status: "ok", runtime: "node", dataDir: DATA_DIR });
    }

    if (req.method === "GET" && url.pathname === "/api/runs") {
      const baseUrl = url.searchParams.get("baseUrl");
      const runs = baseUrl ? await listSummaries(baseUrl) : await listAllSummaries();
      return json(res, 200, {
        hasSavedRun: runs.length > 0,
        latest: runs[0] || null,
        runs
      });
    }

    if (req.method === "POST" && url.pathname === "/api/crawl") {
      const body = await readJson(req);
      const baseUrl = body.baseUrl || DEFAULT_BASE;
      const maxDepth = clamp(Number(body.maxDepth || DEFAULT_MAX_DEPTH), 0, 8);
      const maxPages = clamp(Number(body.maxPages || DEFAULT_MAX_PAGES), 1, 500);

      const latest = await latestFor(baseUrl);
      if (latest && body.recrawl !== true) {
        return json(res, 200, {
          reused: true,
          run: summarize(latest),
          message: "Using the saved crawl. Send recrawl=true to crawl again."
        });
      }

      const run = await crawl({ baseUrl, maxDepth, maxPages });
      await saveRun(run);
      return json(res, 201, { reused: false, run: summarize(run) });
    }

    if (req.method === "GET" && url.pathname === "/api/search") {
      const baseUrl = url.searchParams.get("baseUrl");
      const query = url.searchParams.get("q");
      const limit = clamp(Number(url.searchParams.get("limit") || 10), 1, 50);

      if (!baseUrl) {
        return json(res, 400, { error: "baseUrl is required." });
      }
      if (!query) {
        return json(res, 400, { error: "q is required." });
      }

      const run = await latestFor(baseUrl);
      if (!run) {
        return json(res, 404, { error: "No saved crawl exists for this base URL yet." });
      }

      return json(res, 200, {
        query,
        run: summarize(run),
        results: search(run, query, limit)
      });
    }

    json(res, 404, { error: "Not found." });
  } catch (error) {
    json(res, 500, { error: error.message || "Server error." });
  }
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`Crawler search API running at http://127.0.0.1:${PORT}`);
  console.log(`Saved crawl runs: ${DATA_DIR}`);
});

async function crawl({ baseUrl, maxDepth, maxPages }) {
  const normalizedBaseUrl = normalizeUrl(baseUrl);
  if (!normalizedBaseUrl) {
    throw new Error("Base URL must be an absolute http(s) URL.");
  }

  const startedAt = Date.now();
  const queue = [{ url: normalizedBaseUrl, depth: 0 }];
  const seenUrls = new Set([normalizedBaseUrl]);
  const contentHashes = new Set();
  const pages = [];

  while (queue.length > 0 && pages.length < maxPages) {
    const current = queue.shift();
    const fetched = await fetchPage(current.url);
    if (!fetched) {
      continue;
    }

    const outgoingLinks = unique(
      fetched.links
        .map((link) => normalizeUrl(link))
        .filter((link) => link && isInScope(link, normalizedBaseUrl))
    );

    if (current.depth < maxDepth) {
      for (const link of outgoingLinks) {
        if (!seenUrls.has(link)) {
          seenUrls.add(link);
          queue.push({ url: link, depth: current.depth + 1 });
        }
      }
    }

    const pageHash = sha256(normalizeContent(`${fetched.title}\n${fetched.text}`));
    if (contentHashes.has(pageHash)) {
      continue;
    }
    contentHashes.add(pageHash);

    pages.push({
      url: current.url,
      title: fetched.title || current.url,
      text: fetched.text,
      outgoingLinks,
      contentHash: pageHash,
      depth: current.depth,
      fetchedAtEpochMillis: Date.now()
    });
  }

  return {
    id: `${timestampId()}-${crypto.randomBytes(4).toString("hex")}`,
    baseUrl,
    normalizedBaseUrl,
    createdAt: new Date().toISOString(),
    maxDepth,
    maxPages,
    durationMillis: Date.now() - startedAt,
    pages
  };
}

async function fetchPage(url) {
  try {
    const response = await fetch(url, {
      redirect: "follow",
      headers: { "user-agent": USER_AGENT }
    });
    const contentType = response.headers.get("content-type") || "";
    if (!response.ok || !contentType.toLowerCase().includes("text/html")) {
      return null;
    }

    const html = await response.text();
    return {
      title: decodeHtml(matchFirst(html, /<title[^>]*>([\s\S]*?)<\/title>/i) || ""),
      text: htmlToText(html),
      links: extractLinks(html, url)
    };
  } catch {
    return null;
  }
}

function search(run, query, limit) {
  const queryTokens = unique(tokenize(query));
  if (queryTokens.length === 0) {
    return [];
  }

  const ranks = pageRank(run);
  const maxRank = Math.max(1, ...Object.values(ranks));
  const termFrequencies = new Map();
  const documentFrequencies = new Map();
  const documentLengths = new Map();

  for (const page of run.pages || []) {
    const tokens = tokenize(`${page.title || ""} ${page.text || ""}`);
    const counts = new Map();
    const seen = new Set();
    for (const token of tokens) {
      counts.set(token, (counts.get(token) || 0) + 1);
      seen.add(token);
    }
    termFrequencies.set(page.url, counts);
    documentLengths.set(page.url, Math.max(1, tokens.length));
    for (const token of seen) {
      documentFrequencies.set(token, (documentFrequencies.get(token) || 0) + 1);
    }
  }

  return (run.pages || [])
    .map((page) => {
      const counts = termFrequencies.get(page.url) || new Map();
      const titleTokens = tokenize(page.title || "");
      const loweredUrl = page.url.toLowerCase();
      let lexicalScore = 0;
      let matches = 0;

      for (const token of queryTokens) {
        const termCount = counts.get(token) || 0;
        const titleCount = titleTokens.filter((value) => value === token).length;
        const urlMatch = loweredUrl.includes(token);
        if (termCount > 0 || titleCount > 0 || urlMatch) {
          matches += 1;
        }

        const idf = Math.log(1 + ((run.pages.length + 1) / ((documentFrequencies.get(token) || 0) + 1))) + 1;
        lexicalScore += ((termCount / Math.sqrt(documentLengths.get(page.url) || 1)) + (titleCount * 2.25) + (urlMatch ? 0.35 : 0)) * idf;
      }

      if (matches === 0) {
        return null;
      }

      const coverage = matches / queryTokens.length;
      lexicalScore *= 0.65 + coverage;
      const normalizedRank = (ranks[page.url] || 0) / maxRank;
      const score = lexicalScore + (0.25 * normalizedRank);

      return {
        url: page.url,
        title: page.title || page.url,
        snippet: snippet(page.text || "", queryTokens),
        score: round(score),
        lexicalScore: round(lexicalScore),
        pageRank: round(ranks[page.url] || 0),
        termMatches: matches
      };
    })
    .filter(Boolean)
    .sort((left, right) => right.score - left.score || right.pageRank - left.pageRank || left.title.localeCompare(right.title))
    .slice(0, limit);
}

function pageRank(run) {
  const pages = run.pages || [];
  if (pages.length === 0) {
    return {};
  }

  const urls = new Set(pages.map((page) => page.url));
  let ranks = Object.fromEntries(pages.map((page) => [page.url, 1 / pages.length]));
  const damping = 0.85;

  for (let i = 0; i < 30; i += 1) {
    const next = Object.fromEntries(pages.map((page) => [page.url, (1 - damping) / pages.length]));

    for (const page of pages) {
      const outgoing = unique((page.outgoingLinks || []).filter((link) => urls.has(link) && link !== page.url));
      if (outgoing.length === 0) {
        const share = (damping * ranks[page.url]) / pages.length;
        for (const target of urls) {
          next[target] += share;
        }
      } else {
        const share = (damping * ranks[page.url]) / outgoing.length;
        for (const target of outgoing) {
          next[target] += share;
        }
      }
    }
    ranks = next;
  }

  return ranks;
}

async function saveRun(run) {
  const dir = directoryFor(run.normalizedBaseUrl);
  await fs.mkdir(dir, { recursive: true });
  await fs.writeFile(path.join(dir, `${run.id}.json`), JSON.stringify(run, null, 2));
}

async function latestFor(baseUrl) {
  const runs = await listRuns(baseUrl);
  return runs[0] || null;
}

async function listSummaries(baseUrl) {
  return (await listRuns(baseUrl)).map(summarize);
}

async function listAllSummaries() {
  try {
    const baseDirs = await fs.readdir(DATA_DIR, { withFileTypes: true });
    const runs = [];
    for (const dirent of baseDirs) {
      if (!dirent.isDirectory()) {
        continue;
      }
      const files = await fs.readdir(path.join(DATA_DIR, dirent.name));
      for (const file of files.filter((name) => name.endsWith(".json"))) {
        runs.push(JSON.parse(await fs.readFile(path.join(DATA_DIR, dirent.name, file), "utf8")));
      }
    }
    return runs.sort(newestFirst).map(summarize);
  } catch {
    return [];
  }
}

async function listRuns(baseUrl) {
  const normalized = normalizeUrl(baseUrl);
  if (!normalized) {
    return [];
  }

  try {
    const dir = directoryFor(normalized);
    const files = await fs.readdir(dir);
    const runs = [];
    for (const file of files.filter((name) => name.endsWith(".json"))) {
      runs.push(JSON.parse(await fs.readFile(path.join(dir, file), "utf8")));
    }
    return runs.sort(newestFirst);
  } catch {
    return [];
  }
}

function summarize(run) {
  return {
    id: run.id,
    baseUrl: run.baseUrl,
    normalizedBaseUrl: run.normalizedBaseUrl,
    createdAt: run.createdAt,
    pageCount: (run.pages || []).length,
    linkCount: unique((run.pages || []).flatMap((page) => page.outgoingLinks || [])).length,
    totalWords: (run.pages || []).reduce((total, page) => total + tokenize(page.text || "").length, 0),
    maxDepth: run.maxDepth,
    maxPages: run.maxPages,
    durationMillis: run.durationMillis
  };
}

function normalizeUrl(rawUrl) {
  if (!rawUrl || !String(rawUrl).trim()) {
    return null;
  }

  try {
    const url = new URL(String(rawUrl).trim());
    if (!["http:", "https:"].includes(url.protocol)) {
      return null;
    }

    url.hash = "";
    url.protocol = url.protocol.toLowerCase();
    url.hostname = url.hostname.toLowerCase();
    if ((url.protocol === "http:" && url.port === "80") || (url.protocol === "https:" && url.port === "443")) {
      url.port = "";
    }
    if (!url.pathname) {
      url.pathname = "/";
    }

    const keptParams = [...url.searchParams.entries()]
      .filter(([key]) => !isTrackingParam(key))
      .sort(([left], [right]) => left.localeCompare(right));
    url.search = "";
    for (const [key, value] of keptParams) {
      url.searchParams.append(key, value);
    }

    return url.toString();
  } catch {
    return null;
  }
}

function isInScope(candidateUrl, baseUrl) {
  const candidate = new URL(candidateUrl);
  const base = new URL(baseUrl);
  if (candidate.protocol !== base.protocol || candidate.hostname !== base.hostname || candidate.port !== base.port) {
    return false;
  }

  const basePath = base.pathname || "/";
  const candidatePath = candidate.pathname || "/";
  if (basePath === "/") {
    return true;
  }
  return basePath.endsWith("/")
    ? candidatePath.startsWith(basePath)
    : candidatePath === basePath || candidatePath.startsWith(`${basePath}/`);
}

function extractLinks(html, pageUrl) {
  const links = [];
  const quoted = /<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>/gi;
  const unquoted = /<a\s+[^>]*href\s*=\s*([^\s>]+)[^>]*>/gi;
  for (const regex of [quoted, unquoted]) {
    let match;
    while ((match = regex.exec(html))) {
      try {
        links.push(new URL(decodeHtml(match[1]), pageUrl).href);
      } catch {
        // Skip invalid links.
      }
    }
  }
  return unique(links);
}

function htmlToText(html) {
  return decodeHtml(
    html
      .replace(/<script[\s\S]*?<\/script>/gi, " ")
      .replace(/<style[\s\S]*?<\/style>/gi, " ")
      .replace(/<[^>]+>/g, " ")
      .replace(/\s+/g, " ")
      .trim()
  );
}

function decodeHtml(value) {
  return String(value)
    .replace(/&nbsp;/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, "\"")
    .replace(/&#39;/g, "'");
}

function snippet(text, queryTokens) {
  const compact = String(text || "").replace(/\s+/g, " ").trim();
  if (!compact) {
    return "";
  }

  const lowered = compact.toLowerCase();
  const firstMatch = queryTokens.map((token) => lowered.indexOf(token)).filter((index) => index >= 0).sort((a, b) => a - b)[0] || 0;
  const start = Math.max(0, firstMatch - 80);
  const end = Math.min(compact.length, firstMatch + 220);
  return `${start > 0 ? "..." : ""}${compact.slice(start, end)}${end < compact.length ? "..." : ""}`;
}

function tokenize(text) {
  return String(text || "").toLowerCase().match(/[a-z0-9]+/g) || [];
}

function directoryFor(normalizedBaseUrl) {
  return path.join(DATA_DIR, sha256(normalizedBaseUrl).slice(0, 16));
}

function timestampId() {
  const now = new Date();
  const pad = (value) => String(value).padStart(2, "0");
  return `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`;
}

function newestFirst(left, right) {
  return String(right.createdAt || "").localeCompare(String(left.createdAt || ""));
}

function normalizeContent(content) {
  return String(content || "").toLowerCase().replace(/\s+/g, " ").trim();
}

function sha256(value) {
  return crypto.createHash("sha256").update(String(value)).digest("hex");
}

function matchFirst(text, regex) {
  const match = regex.exec(text);
  return match ? match[1] : null;
}

function unique(values) {
  return [...new Set(values)];
}

function clamp(value, min, max) {
  if (!Number.isFinite(value)) {
    return min;
  }
  return Math.min(max, Math.max(min, value));
}

function round(value) {
  return Math.round(value * 100000) / 100000;
}

function isTrackingParam(key) {
  const lowered = String(key || "").toLowerCase();
  return lowered.startsWith("utm_") || ["fbclid", "gclid", "mc_cid", "mc_eid"].includes(lowered);
}

async function readJson(req) {
  const chunks = [];
  for await (const chunk of req) {
    chunks.push(chunk);
  }
  const raw = Buffer.concat(chunks).toString("utf8").trim();
  return raw ? JSON.parse(raw) : {};
}

function setCors(res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET,POST,OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
}

function json(res, status, payload) {
  const body = JSON.stringify(payload, null, 2);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(body)
  });
  res.end(body);
}
