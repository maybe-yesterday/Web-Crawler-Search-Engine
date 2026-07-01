package com.crawlerengine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class CrawlStoreTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void savesRunsAndReturnsLatestForBaseUrl() throws IOException {
        CrawlStore store = new CrawlStore(temporaryFolder.newFolder("runs").toPath());
        CrawlRun oldRun = run("old", "2026-06-29T00:00:00Z");
        CrawlRun newRun = run("new", "2026-06-30T00:00:00Z");

        store.save(oldRun);
        store.save(newRun);

        Optional<CrawlRun> latest = store.latestFor("https://example.com/docs/");

        assertTrue(latest.isPresent());
        assertEquals("new", latest.get().getId());
        assertEquals(2, store.listSummaries("https://example.com/docs/").size());
    }

    private CrawlRun run(String id, String createdAt) {
        return new CrawlRun(
                id,
                "https://example.com/docs/",
                "https://example.com/docs/",
                createdAt,
                1,
                10,
                5,
                Arrays.asList(new PageRecord(
                        "https://example.com/docs/",
                        "Home",
                        "java",
                        Arrays.asList(),
                        WebCrawler.contentHash("Home\njava"),
                        0,
                        0)));
    }
}
