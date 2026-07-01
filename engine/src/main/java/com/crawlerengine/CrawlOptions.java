package com.crawlerengine;

public class CrawlOptions {
    public static final int DEFAULT_MAX_DEPTH = 2;
    public static final int DEFAULT_MAX_PAGES = 80;
    public static final int DEFAULT_TIMEOUT_MILLIS = 8000;

    private final String baseUrl;
    private final int maxDepth;
    private final int maxPages;
    private final int timeoutMillis;

    public CrawlOptions(String baseUrl) {
        this(baseUrl, DEFAULT_MAX_DEPTH, DEFAULT_MAX_PAGES, DEFAULT_TIMEOUT_MILLIS);
    }

    public CrawlOptions(String baseUrl, int maxDepth, int maxPages, int timeoutMillis) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("baseUrl is required");
        }
        this.baseUrl = baseUrl.trim();
        this.maxDepth = Math.max(0, maxDepth);
        this.maxPages = Math.max(1, maxPages);
        this.timeoutMillis = Math.max(1000, timeoutMillis);
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public int getMaxDepth() {
        return maxDepth;
    }

    public int getMaxPages() {
        return maxPages;
    }

    public int getTimeoutMillis() {
        return timeoutMillis;
    }
}
