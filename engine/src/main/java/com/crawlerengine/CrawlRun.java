package com.crawlerengine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class CrawlRun {
    private String id;
    private String baseUrl;
    private String normalizedBaseUrl;
    private String createdAt;
    private int maxDepth;
    private int maxPages;
    private long durationMillis;
    private List<PageRecord> pages;

    public CrawlRun() {
        this.pages = new ArrayList<PageRecord>();
    }

    public CrawlRun(
            String id,
            String baseUrl,
            String normalizedBaseUrl,
            String createdAt,
            int maxDepth,
            int maxPages,
            long durationMillis,
            List<PageRecord> pages) {
        this.id = id;
        this.baseUrl = baseUrl;
        this.normalizedBaseUrl = normalizedBaseUrl;
        this.createdAt = createdAt;
        this.maxDepth = maxDepth;
        this.maxPages = maxPages;
        this.durationMillis = durationMillis;
        this.pages = new ArrayList<PageRecord>(pages == null
                ? Collections.<PageRecord>emptyList()
                : pages);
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

    public int getMaxDepth() {
        return maxDepth;
    }

    public int getMaxPages() {
        return maxPages;
    }

    public long getDurationMillis() {
        return durationMillis;
    }

    public List<PageRecord> getPages() {
        if (pages == null) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(pages);
    }

    public int getPageCount() {
        return getPages().size();
    }

    public int getLinkCount() {
        Set<String> uniqueLinks = new LinkedHashSet<String>();
        for (PageRecord page : getPages()) {
            uniqueLinks.addAll(page.getOutgoingLinks());
        }
        return uniqueLinks.size();
    }

    public int getTotalWords() {
        int total = 0;
        for (PageRecord page : getPages()) {
            total += page.getWordCount();
        }
        return total;
    }
}
