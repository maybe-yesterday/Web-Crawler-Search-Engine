package com.crawlerengine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class SearchEngineTest {
    @Test
    public void pageRankBreaksLexicalTiesTowardLinkedPages() {
        PageRecord pageA = page(
                "https://example.com/docs/a.html",
                "A",
                "java inheritance",
                Arrays.asList("https://example.com/docs/b.html"));
        PageRecord pageB = page(
                "https://example.com/docs/b.html",
                "B",
                "java inheritance",
                Collections.<String>emptyList());
        PageRecord pageC = page(
                "https://example.com/docs/c.html",
                "C",
                "java inheritance",
                Arrays.asList("https://example.com/docs/b.html"));
        CrawlRun run = new CrawlRun(
                "run",
                "https://example.com/docs/",
                "https://example.com/docs/",
                "2026-06-30T00:00:00Z",
                1,
                10,
                5,
                Arrays.asList(pageA, pageB, pageC));

        List<SearchResult> results = new SearchEngine(run).search("java", 3);

        assertEquals("https://example.com/docs/b.html", results.get(0).getUrl());
        assertTrue(results.get(0).getPageRank() > results.get(1).getPageRank());
    }

    private PageRecord page(String url, String title, String text, List<String> links) {
        return new PageRecord(
                url,
                title,
                text,
                links,
                WebCrawler.contentHash(title + "\n" + text),
                0,
                0);
    }
}
