package com.crawlerengine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PageRecord {
    private String url;
    private String title;
    private String text;
    private List<String> outgoingLinks;
    private String contentHash;
    private int depth;
    private long fetchedAtEpochMillis;

    public PageRecord() {
        this.outgoingLinks = new ArrayList<String>();
    }

    public PageRecord(
            String url,
            String title,
            String text,
            List<String> outgoingLinks,
            String contentHash,
            int depth,
            long fetchedAtEpochMillis) {
        this.url = url;
        this.title = title == null ? "" : title;
        this.text = text == null ? "" : text;
        this.outgoingLinks = new ArrayList<String>(outgoingLinks == null
                ? Collections.<String>emptyList()
                : outgoingLinks);
        this.contentHash = contentHash;
        this.depth = depth;
        this.fetchedAtEpochMillis = fetchedAtEpochMillis;
    }

    public String getUrl() {
        return url;
    }

    public String getTitle() {
        return title == null || title.trim().isEmpty() ? url : title;
    }

    public String getText() {
        return text == null ? "" : text;
    }

    public List<String> getOutgoingLinks() {
        if (outgoingLinks == null) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(outgoingLinks);
    }

    public String getContentHash() {
        return contentHash;
    }

    public int getDepth() {
        return depth;
    }

    public long getFetchedAtEpochMillis() {
        return fetchedAtEpochMillis;
    }

    public int getWordCount() {
        String compact = getText().trim();
        if (compact.isEmpty()) {
            return 0;
        }
        return compact.split("\\s+").length;
    }
}
