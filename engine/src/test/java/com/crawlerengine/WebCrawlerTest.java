package com.crawlerengine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class WebCrawlerTest {
    @Test
    public void crawlStaysInsideBasePathAndDeduplicatesContent() {
        String baseUrl = "https://example.com/docs/";
        Map<String, FetchedPage> pages = new HashMap<String, FetchedPage>();
        pages.put(baseUrl, new FetchedPage(
                baseUrl,
                "Home",
                "Welcome to the docs.",
                Arrays.asList(
                        "https://example.com/docs/a.html",
                        "https://example.com/docs/b.html#section",
                        "https://example.com/other/page.html")));
        pages.put("https://example.com/docs/a.html", new FetchedPage(
                "https://example.com/docs/a.html",
                "Lesson",
                "Shared lesson text.",
                Arrays.asList()));
        pages.put("https://example.com/docs/b.html", new FetchedPage(
                "https://example.com/docs/b.html",
                "Lesson",
                "Shared lesson text.",
                Arrays.asList()));

        WebCrawler crawler = new WebCrawler(
                new CrawlOptions(baseUrl, 2, 20, 1000),
                new FakeFetcher(pages));
        CrawlRun run = crawler.crawl();

        assertEquals(2, run.getPageCount());
        assertTrue(containsUrl(run, baseUrl));
        assertTrue(containsUrl(run, "https://example.com/docs/a.html"));
        assertFalse(containsUrl(run, "https://example.com/other/page.html"));
    }

    @Test
    public void normalizesUrlsForFragmentsTrackingParamsAndDefaultPorts() {
        assertEquals(
                "https://example.com/docs/page.html?a=1&b=2",
                WebCrawler.normalizeUrl("https://EXAMPLE.com:443/docs/page.html?b=2&utm_source=x&a=1#top"));
    }

    private boolean containsUrl(CrawlRun run, String url) {
        for (PageRecord page : run.getPages()) {
            if (page.getUrl().equals(url)) {
                return true;
            }
        }
        return false;
    }

    private static class FakeFetcher implements PageFetcher {
        private final Map<String, FetchedPage> pages;

        private FakeFetcher(Map<String, FetchedPage> pages) {
            this.pages = pages;
        }

        public FetchedPage fetch(String url, int timeoutMillis) throws IOException {
            return pages.get(url);
        }
    }
}
