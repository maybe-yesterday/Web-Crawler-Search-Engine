package com.crawlerengine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

public class CrawlerServer {
    private final CrawlStore store;
    private final Gson gson;
    private HttpServer server;

    public CrawlerServer() {
        this(new CrawlStore());
    }

    public CrawlerServer(CrawlStore store) {
        this.store = store;
        this.gson = new GsonBuilder().setPrettyPrinting().create();
    }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/health", new HttpHandler() {
            public void handle(HttpExchange exchange) throws IOException {
                handleHealth(exchange);
            }
        });
        server.createContext("/api/runs", new HttpHandler() {
            public void handle(HttpExchange exchange) throws IOException {
                handleRuns(exchange);
            }
        });
        server.createContext("/api/crawl", new HttpHandler() {
            public void handle(HttpExchange exchange) throws IOException {
                handleCrawl(exchange);
            }
        });
        server.createContext("/api/search", new HttpHandler() {
            public void handle(HttpExchange exchange) throws IOException {
                handleSearch(exchange);
            }
        });
        server.createContext("/", new HttpHandler() {
            public void handle(HttpExchange exchange) throws IOException {
                handleRoot(exchange);
            }
        });
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        if (handleOptions(exchange)) {
            return;
        }
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("status", "ok");
        response.put("dataDir", store.getRoot().toAbsolutePath().toString());
        sendJson(exchange, 200, response);
    }

    private void handleRuns(HttpExchange exchange) throws IOException {
        if (handleOptions(exchange)) {
            return;
        }
        if (!"GET".equals(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Use GET for /api/runs.");
            return;
        }

        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        String baseUrl = query.get("baseUrl");
        List<CrawlRunSummary> runs = baseUrl == null || baseUrl.trim().isEmpty()
                ? store.listAllSummaries()
                : store.listSummaries(baseUrl);

        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("hasSavedRun", !runs.isEmpty());
        response.put("runs", runs);
        if (!runs.isEmpty()) {
            response.put("latest", runs.get(0));
        }
        sendJson(exchange, 200, response);
    }

    private void handleCrawl(HttpExchange exchange) throws IOException {
        if (handleOptions(exchange)) {
            return;
        }
        if (!"POST".equals(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Use POST for /api/crawl.");
            return;
        }

        CrawlRequest request = gson.fromJson(readBody(exchange), CrawlRequest.class);
        if (request == null || request.baseUrl == null || request.baseUrl.trim().isEmpty()) {
            sendError(exchange, 400, "baseUrl is required.");
            return;
        }

        CrawlOptions options;
        try {
            options = new CrawlOptions(
                    request.baseUrl,
                    valueOrDefault(request.maxDepth, CrawlOptions.DEFAULT_MAX_DEPTH),
                    valueOrDefault(request.maxPages, CrawlOptions.DEFAULT_MAX_PAGES),
                    CrawlOptions.DEFAULT_TIMEOUT_MILLIS);
        } catch (IllegalArgumentException e) {
            sendError(exchange, 400, e.getMessage());
            return;
        }

        Optional<CrawlRun> latest = store.latestFor(options.getBaseUrl());
        if (latest.isPresent() && !Boolean.TRUE.equals(request.recrawl)) {
            Map<String, Object> response = new LinkedHashMap<String, Object>();
            response.put("reused", true);
            response.put("run", CrawlRunSummary.from(latest.get()));
            response.put("message", "Using the saved crawl. Send recrawl=true to crawl again.");
            sendJson(exchange, 200, response);
            return;
        }

        CrawlRun run = new WebCrawler(options).crawl();
        store.save(run);

        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("reused", false);
        response.put("run", CrawlRunSummary.from(run));
        sendJson(exchange, 201, response);
    }

    private void handleSearch(HttpExchange exchange) throws IOException {
        if (handleOptions(exchange)) {
            return;
        }
        if (!"GET".equals(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Use GET for /api/search.");
            return;
        }

        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        String baseUrl = query.get("baseUrl");
        String searchQuery = query.get("q");
        int limit = parseInt(query.get("limit"), 10);

        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            sendError(exchange, 400, "baseUrl is required.");
            return;
        }
        if (searchQuery == null || searchQuery.trim().isEmpty()) {
            sendError(exchange, 400, "q is required.");
            return;
        }

        Optional<CrawlRun> latest = store.latestFor(baseUrl);
        if (!latest.isPresent()) {
            sendError(exchange, 404, "No saved crawl exists for this base URL yet.");
            return;
        }

        SearchEngine searchEngine = new SearchEngine(latest.get());
        List<SearchResult> results = searchEngine.search(searchQuery, limit);

        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("query", searchQuery);
        response.put("run", CrawlRunSummary.from(latest.get()));
        response.put("results", results);
        sendJson(exchange, 200, response);
    }

    private void handleRoot(HttpExchange exchange) throws IOException {
        if (handleOptions(exchange)) {
            return;
        }
        if (!"GET".equals(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Use GET for /.");
            return;
        }

        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("status", "backend running");
        response.put("frontend", "Run the React app from ../frontend with npm run dev.");
        response.put("api", new String[] { "/api/health", "/api/runs", "/api/crawl", "/api/search" });
        sendJson(exchange, 200, response);
    }

    private boolean handleOptions(HttpExchange exchange) throws IOException {
        addCors(exchange.getResponseHeaders());
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    private void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = gson.toJson(payload).getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        addCors(headers);
        headers.set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private void sendError(HttpExchange exchange, int status, String message) throws IOException {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("error", message);
        sendJson(exchange, status, response);
    }

    private void addCors(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET,POST,OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type");
    }

    private String readBody(HttpExchange exchange) throws IOException {
        byte[] bytes = readAll(exchange.getRequestBody());
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int read;
        while ((read = input.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }

    private Map<String, String> parseQuery(String rawQuery) throws IOException {
        Map<String, String> params = new LinkedHashMap<String, String>();
        if (rawQuery == null || rawQuery.trim().isEmpty()) {
            return params;
        }

        String[] pairs = rawQuery.split("&");
        for (String pair : pairs) {
            int equals = pair.indexOf('=');
            String key = equals >= 0 ? pair.substring(0, equals) : pair;
            String value = equals >= 0 ? pair.substring(equals + 1) : "";
            params.put(
                    URLDecoder.decode(key, "UTF-8"),
                    URLDecoder.decode(value, "UTF-8"));
        }
        return params;
    }

    private int valueOrDefault(Integer value, int fallback) {
        return value == null ? fallback : value.intValue();
    }

    private int parseInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static class CrawlRequest {
        private String baseUrl;
        private Integer maxDepth;
        private Integer maxPages;
        private Boolean recrawl;
    }
}
