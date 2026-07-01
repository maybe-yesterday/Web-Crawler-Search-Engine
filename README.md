# Web Crawler Search Engine

A one-base-site web crawler and search engine.
I originally built this to help me prep for my CSE 123 finals.
The upgraded version keeps the original idea while adding a React frontend, saved crawl runs, deduplication, and stronger ranking.
Hopefully it will help you also :D

## What changed

- React web UI source lives in `frontend/`
- Node backend runs as an API server at `http://127.0.0.1:8080`
- Java backend is kept as an optional Maven version
- Crawl results are saved under `engine/data/runs`
- The UI checks for a saved crawl and asks whether to reuse it or recrawl
- URL normalization and content hashing deduplicate pages
- Search ranking combines term relevance, title/url boosts, and PageRank over the crawled link graph
- HTTP API endpoints for runs, crawling, and search

## Run

The easiest local path uses Node for both the API and React dev server:

```powershell
cd frontend
npm install
npm.cmd run dev
```

This starts:

- API: `http://127.0.0.1:8080`
- React UI: `http://localhost:5173`

Open the frontend URL printed by Vite.

## Java backend option

The Java backend is still available if you want to run the Maven version:

```powershell
cd engine
.\run.bat
```

Optional backend port:

```powershell
.\run.bat 9090
```

## Frontend-only development

The editable React app is in `frontend/`.

```bash
cd frontend
npm install
npm run dev:ui
```

The React app calls the backend at `http://127.0.0.1:8080`, so keep either the Node API or Java API running in a second terminal.
To use a different backend URL, copy `frontend/.env.example` to `frontend/.env` and change `VITE_API_BASE`.

## Test

```bash
cd engine
mvn test
```

## API

- `GET /api/runs?baseUrl=...`
- `POST /api/crawl`
- `GET /api/search?baseUrl=...&q=...&limit=10`

Example crawl request:

```json
{
  "baseUrl": "https://courses.cs.washington.edu/courses/cse123/24au/",
  "maxDepth": 2,
  "maxPages": 80,
  "recrawl": false
}
```
