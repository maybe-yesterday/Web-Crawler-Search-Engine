import React, { useState } from "react";
import { createRoot } from "react-dom/client";
import "./styles.css";

const DEFAULT_BASE = "https://courses.cs.washington.edu/courses/cse123/24au/";
const API_BASE = import.meta.env.VITE_API_BASE || "http://127.0.0.1:8080";
const BACKEND_OFFLINE_MESSAGE = "Backend API is offline. Start it from the engine folder with .\\run.bat, then try again.";

function Icon({ name }) {
  const icons = {
    search: (
      <>
        <circle cx="11" cy="11" r="7" />
        <path d="m20 20-3.5-3.5" />
      </>
    ),
    refresh: (
      <>
        <path d="M21 12a9 9 0 0 1-15.5 6.2" />
        <path d="M3 12A9 9 0 0 1 18.5 5.8" />
        <path d="M18 2v4h4" />
        <path d="M6 22v-4H2" />
      </>
    ),
    database: (
      <>
        <ellipse cx="12" cy="5" rx="8" ry="3" />
        <path d="M4 5v6c0 1.7 3.6 3 8 3s8-1.3 8-3V5" />
        <path d="M4 11v6c0 1.7 3.6 3 8 3s8-1.3 8-3v-6" />
      </>
    ),
    globe: (
      <>
        <circle cx="12" cy="12" r="9" />
        <path d="M3 12h18" />
        <path d="M12 3c2.5 2.5 3.7 5.5 3.7 9S14.5 18.5 12 21" />
        <path d="M12 3c-2.5 2.5-3.7 5.5-3.7 9s1.2 6.5 3.7 9" />
      </>
    ),
    external: (
      <>
        <path d="M14 3h7v7" />
        <path d="M10 14 21 3" />
        <path d="M21 14v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5" />
      </>
    ),
    activity: <path d="M3 12h4l3 8 4-16 3 8h4" />
  };

  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {icons[name] || icons.activity}
    </svg>
  );
}

function App() {
  const [baseUrl, setBaseUrl] = useState(DEFAULT_BASE);
  const [query, setQuery] = useState("");
  const [maxDepth, setMaxDepth] = useState(2);
  const [maxPages, setMaxPages] = useState(80);
  const [runs, setRuns] = useState([]);
  const [activeRun, setActiveRun] = useState(null);
  const [results, setResults] = useState([]);
  const [pendingRun, setPendingRun] = useState(null);
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState("");
  const [backendStatus, setBackendStatus] = useState("unknown");

  async function api(path, options) {
    let response;
    try {
      response = await fetch(`${API_BASE}${path}`, options);
    } catch (err) {
      setBackendStatus("offline");
      throw new Error(BACKEND_OFFLINE_MESSAGE);
    }

    const contentType = response.headers.get("content-type") || "";
    const payload = contentType.includes("application/json") ? await response.json() : { error: await response.text() };
    setBackendStatus("online");
    if (!response.ok) {
      throw new Error(payload.error || BACKEND_OFFLINE_MESSAGE);
    }
    return payload;
  }

  async function checkBackend() {
    setError("");
    setNotice("");
    setLoading("health");

    try {
      await api("/api/health");
      setNotice(`Backend connected at ${API_BASE}.`);
      await refreshRuns();
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading("");
    }
  }

  async function refreshRuns() {
    if (!baseUrl.trim()) {
      return null;
    }

    try {
      const payload = await api(`/api/runs?baseUrl=${encodeURIComponent(baseUrl.trim())}`);
      setRuns(payload.runs || []);
      setActiveRun((current) => current || payload.latest || null);
      return payload;
    } catch (err) {
      setError(err.message);
      return null;
    }
  }

  async function prepareCrawl(event) {
    event.preventDefault();
    setError("");
    setNotice("");
    setResults([]);
    setLoading("runs");

    try {
      const payload = await refreshRuns();
      if (payload?.hasSavedRun && payload.latest) {
        setPendingRun(payload.latest);
        setLoading("");
        return;
      }
      if (payload) {
        await runCrawl(true);
      }
    } catch (err) {
      setError(err.message);
      setLoading("");
    }
  }

  function useSavedRun(run) {
    setPendingRun(null);
    setActiveRun(run);
    setNotice(`Loaded the saved crawl from ${formatDate(run.createdAt)}.`);
  }

  async function runCrawl(force) {
    setPendingRun(null);
    setError("");
    setNotice("");
    setLoading("crawl");

    try {
      const payload = await api("/api/crawl", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          baseUrl: baseUrl.trim(),
          maxDepth: Number(maxDepth),
          maxPages: Number(maxPages),
          recrawl: Boolean(force)
        })
      });
      setActiveRun(payload.run);
      setNotice(payload.reused ? "Using the saved crawl." : "Crawl finished and was saved.");
      await refreshRuns();
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading("");
    }
  }

  async function search(event) {
    event.preventDefault();
    if (!query.trim()) {
      setError("Enter a search query.");
      return;
    }

    setError("");
    setNotice("");
    setLoading("search");

    try {
      const payload = await api(`/api/search?baseUrl=${encodeURIComponent(baseUrl.trim())}&q=${encodeURIComponent(query.trim())}&limit=12`);
      setActiveRun(payload.run);
      setResults(payload.results || []);
      setNotice(`${(payload.results || []).length} ranked result(s) found.`);
    } catch (err) {
      setResults([]);
      setError(err.message);
    } finally {
      setLoading("");
    }
  }

  return (
    <div className="app-shell">
      <Header activeRun={activeRun} />
      <main className="workspace">
        <section className="control-panel" aria-label="Crawler controls">
          <form onSubmit={prepareCrawl} className="stack">
            <Field label="Base site" value={baseUrl} onChange={setBaseUrl} onBlur={refreshRuns} icon="globe" placeholder="https://example.com/docs/" />
            <div className="split">
              <NumberField label="Depth" value={maxDepth} min="0" max="6" onChange={setMaxDepth} />
              <NumberField label="Pages" value={maxPages} min="1" max="500" onChange={setMaxPages} />
            </div>
            <button className="button primary" type="submit" disabled={loading === "crawl" || loading === "runs"}>
              <Icon name="refresh" />
              {loading === "crawl" ? "Crawling..." : "Prepare crawl"}
            </button>
            <button className="button secondary" type="button" onClick={checkBackend} disabled={loading === "health"}>
              <Icon name="activity" />
              {loading === "health" ? "Checking..." : "Check backend"}
            </button>
          </form>
          <BackendStatus status={backendStatus} apiBase={API_BASE} />
          <RunPanel runs={runs} activeRun={activeRun} onUseRun={useSavedRun} loading={loading} />
        </section>

        <section className="search-panel" aria-label="Search">
          <form className="searchbar" onSubmit={search}>
            <div className="search-input">
              <Icon name="search" />
              <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search the saved crawl" aria-label="Search query" />
            </div>
            <button className="button dark" type="submit" disabled={loading === "search"}>
              <Icon name="search" />
              {loading === "search" ? "Searching..." : "Search"}
            </button>
          </form>
          <StatusMessages error={error} notice={notice} />
          <Metrics run={activeRun} />
          <CrawlMap run={activeRun} />
          <Results results={results} />
        </section>
      </main>

      {pendingRun && (
        <SavedRunDialog
          run={pendingRun}
          onUse={() => useSavedRun(pendingRun)}
          onRecrawl={() => runCrawl(true)}
          onCancel={() => setPendingRun(null)}
        />
      )}
    </div>
  );
}

function BackendStatus({ status, apiBase }) {
  const label = status === "online" ? "Backend online" : status === "offline" ? "Backend offline" : "Backend not checked";
  return (
    <div className={`backend-status ${status}`}>
      <span>{label}</span>
      <code>{apiBase}</code>
    </div>
  );
}

function Header({ activeRun }) {
  return (
    <header className="topbar">
      <div className="brand">
        <div className="brand-mark">
          <Icon name="activity" />
        </div>
        <div>
          <h1>Crawler Search Engine</h1>
          <p>{activeRun ? `${activeRun.pageCount} pages indexed` : "One-base-site crawler"}</p>
        </div>
      </div>
      <div className="topbar-status">
        <Icon name="database" />
        {activeRun ? `Saved ${formatDate(activeRun.createdAt)}` : "No active crawl"}
      </div>
    </header>
  );
}

function Field({ label, value, onChange, onBlur, icon, placeholder }) {
  return (
    <label className="field">
      <span>{label}</span>
      <div className="input-wrap">
        <Icon name={icon} />
        <input value={value} placeholder={placeholder} onBlur={onBlur} onChange={(event) => onChange(event.target.value)} />
      </div>
    </label>
  );
}

function NumberField({ label, value, min, max, onChange }) {
  return (
    <label className="field">
      <span>{label}</span>
      <input type="number" value={value} min={min} max={max} onChange={(event) => onChange(event.target.value)} />
    </label>
  );
}

function RunPanel({ runs, activeRun, onUseRun, loading }) {
  return (
    <div className="run-panel">
      <div className="panel-title">
        <Icon name="database" />
        Saved runs
      </div>
      {runs.length === 0 ? (
        <p className="muted">{loading === "runs" ? "Checking saved runs..." : "No saved crawl for this base site yet."}</p>
      ) : (
        <div className="run-list">
          {runs.slice(0, 4).map((run) => {
            const isActive = activeRun?.id === run.id;
            return (
              <button key={run.id} className={isActive ? "run-item active" : "run-item"} type="button" onClick={() => onUseRun(run)}>
                <strong>{formatDate(run.createdAt)}</strong>
                <span>{run.pageCount} pages, {run.linkCount} links</span>
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}

function Metrics({ run }) {
  const metrics = [
    ["Pages", run ? run.pageCount : 0],
    ["Links", run ? run.linkCount : 0],
    ["Words", run ? compactNumber(run.totalWords) : 0],
    ["Time", run ? `${Math.max(1, Math.round(run.durationMillis / 1000))}s` : "0s"]
  ];

  return (
    <div className="metrics">
      {metrics.map(([label, value]) => (
        <div className="metric" key={label}>
          <span>{label}</span>
          <strong>{value}</strong>
        </div>
      ))}
    </div>
  );
}

function CrawlMap({ run }) {
  const count = run ? Math.min(18, Math.max(6, run.pageCount)) : 6;
  return (
    <div className="crawl-map" aria-hidden="true">
      {Array.from({ length: count }).map((_, index) => {
        const size = 10 + ((index * 7) % 18);
        return (
          <span
            key={index}
            className={`map-node tone-${index % 4}`}
            style={{ width: `${size}px`, height: `${size}px`, left: `${(index * 37) % 92}%`, top: `${12 + ((index * 19) % 72)}%` }}
          />
        );
      })}
    </div>
  );
}

function Results({ results }) {
  if (results.length === 0) {
    return (
      <div className="empty-state">
        <Icon name="search" />
        <strong>No results yet</strong>
        <span>Crawl or load a saved run, then search it.</span>
      </div>
    );
  }

  return (
    <div className="results">
      {results.map((result, index) => (
        <article className="result-card" key={result.url}>
          <div className="result-rank">{String(index + 1).padStart(2, "0")}</div>
          <div className="result-body">
            <a href={result.url} target="_blank" rel="noreferrer" className="result-title">
              {result.title || result.url}
              <Icon name="external" />
            </a>
            <p className="result-url">{result.url}</p>
            <p className="snippet">{result.snippet || "No preview text available."}</p>
            <div className="badges">
              <span>score {result.score}</span>
              <span>rank {result.pageRank}</span>
              <span>{result.termMatches} term match{result.termMatches === 1 ? "" : "es"}</span>
            </div>
          </div>
        </article>
      ))}
    </div>
  );
}

function StatusMessages({ error, notice }) {
  return (
    <>
      {error && <div className="message error">{error}</div>}
      {notice && <div className="message notice">{notice}</div>}
    </>
  );
}

function SavedRunDialog({ run, onUse, onRecrawl, onCancel }) {
  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal">
        <h2>Saved crawl found</h2>
        <p>
          A previous crawl for this base site was saved on <strong>{formatDate(run.createdAt)}</strong>.
        </p>
        <div className="modal-stats">
          <span>{run.pageCount} pages</span>
          <span>{run.linkCount} links</span>
          <span>{compactNumber(run.totalWords)} words</span>
        </div>
        <div className="modal-actions">
          <button className="button ghost" type="button" onClick={onCancel}>Cancel</button>
          <button className="button secondary" type="button" onClick={onUse}>
            <Icon name="database" />
            Use saved
          </button>
          <button className="button primary" type="button" onClick={onRecrawl}>
            <Icon name="refresh" />
            Recrawl
          </button>
        </div>
      </div>
    </div>
  );
}

function formatDate(value) {
  if (!value) {
    return "unknown";
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return date.toLocaleString([], {
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit"
  });
}

function compactNumber(value) {
  const number = Number(value || 0);
  if (number >= 1000000) {
    return `${(number / 1000000).toFixed(1)}M`;
  }
  if (number >= 1000) {
    return `${(number / 1000).toFixed(1)}k`;
  }
  return String(number);
}

createRoot(document.getElementById("root")).render(<App />);
