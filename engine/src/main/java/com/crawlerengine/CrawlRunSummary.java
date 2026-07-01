package com.crawlerengine;

public class CrawlRunSummary {
    private String id;
    private String baseUrl;
    private String normalizedBaseUrl;
    private String createdAt;
    private int pageCount;
    private int linkCount;
    private int totalWords;
    private int maxDepth;
    private int maxPages;
    private long durationMillis;

    public CrawlRunSummary() {
    }

    public static CrawlRunSummary from(CrawlRun run) {
        CrawlRunSummary summary = new CrawlRunSummary();
        summary.id = run.getId();
        summary.baseUrl = run.getBaseUrl();
        summary.normalizedBaseUrl = run.getNormalizedBaseUrl();
        summary.createdAt = run.getCreatedAt();
        summary.pageCount = run.getPageCount();
        summary.linkCount = run.getLinkCount();
        summary.totalWords = run.getTotalWords();
        summary.maxDepth = run.getMaxDepth();
        summary.maxPages = run.getMaxPages();
        summary.durationMillis = run.getDurationMillis();
        return summary;
    }

    public String getId() {
        return id;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getNormalizedBaseUrl() {
        return normalizedBaseUrl;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public int getPageCount() {
        return pageCount;
    }

    public int getLinkCount() {
        return linkCount;
    }

    public int getTotalWords() {
        return totalWords;
    }

    public int getMaxDepth() {
        return maxDepth;
    }

    public int getMaxPages() {
        return maxPages;
    }

    public long getDurationMillis() {
        return durationMillis;
    }
}
