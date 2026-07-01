package com.crawlerengine;

import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

public class WebCrawler {
    private final CrawlOptions defaultOptions;
    private final PageFetcher fetcher;
    private CrawlRun lastRun;

    public WebCrawler(String link) {
        this(new CrawlOptions(link));
    }

    public WebCrawler(CrawlOptions defaultOptions) {
        this(defaultOptions, new JsoupPageFetcher());
    }

    WebCrawler(CrawlOptions defaultOptions, PageFetcher fetcher) {
        this.defaultOptions = defaultOptions;
        this.fetcher = fetcher;
    }

    public CrawlRun crawl() {
        lastRun = crawl(defaultOptions);
        return lastRun;
    }

    public CrawlRun crawl(CrawlOptions options) {
        String normalizedBaseUrl = normalizeUrl(options.getBaseUrl());
        if (normalizedBaseUrl == null) {
            throw new IllegalArgumentException("Base URL must be an absolute http(s) URL.");
        }

        long startedAt = System.currentTimeMillis();
        Deque<QueueEntry> queue = new ArrayDeque<QueueEntry>();
        Set<String> seenUrls = new LinkedHashSet<String>();
        Set<String> contentHashes = new LinkedHashSet<String>();
        Map<String, PageRecord> pagesByUrl = new LinkedHashMap<String, PageRecord>();

        queue.addLast(new QueueEntry(normalizedBaseUrl, 0));
        seenUrls.add(normalizedBaseUrl);

        while (!queue.isEmpty() && pagesByUrl.size() < options.getMaxPages()) {
            QueueEntry current = queue.removeFirst();
            FetchedPage fetchedPage;
            try {
                fetchedPage = fetcher.fetch(current.url, options.getTimeoutMillis());
            } catch (IOException e) {
                continue;
            }

            if (fetchedPage == null) {
                continue;
            }

            List<String> outgoingLinks = scopedLinks(fetchedPage.getOutgoingLinks(), normalizedBaseUrl);
            if (current.depth < options.getMaxDepth()) {
                for (String link : outgoingLinks) {
                    if (!seenUrls.contains(link)) {
                        seenUrls.add(link);
                        queue.addLast(new QueueEntry(link, current.depth + 1));
                    }
                }
            }

            String contentHash = contentHash(fetchedPage.getTitle() + "\n" + fetchedPage.getText());
            if (contentHashes.contains(contentHash)) {
                continue;
            }
            contentHashes.add(contentHash);

            pagesByUrl.put(current.url, new PageRecord(
                    current.url,
                    fetchedPage.getTitle(),
                    fetchedPage.getText(),
                    outgoingLinks,
                    contentHash,
                    current.depth,
                    System.currentTimeMillis()));
        }

        long durationMillis = System.currentTimeMillis() - startedAt;
        lastRun = new CrawlRun(
                createRunId(),
                options.getBaseUrl(),
                normalizedBaseUrl,
                nowIsoUtc(),
                options.getMaxDepth(),
                options.getMaxPages(),
                durationMillis,
                new ArrayList<PageRecord>(pagesByUrl.values()));
        return lastRun;
    }

    public void crawl(int level, String url) {
        lastRun = crawl(defaultOptions);
    }

    public List<String> search(String query) {
        if (lastRun == null) {
            crawl();
        }

        List<SearchResult> results = new SearchEngine(lastRun).search(query, 10);
        List<String> urls = new ArrayList<String>();
        for (SearchResult result : results) {
            urls.add(result.getUrl());
        }
        return urls;
    }

    public static String normalizeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return null;
        }

        try {
            URI uri = new URI(rawUrl.trim()).normalize();
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) {
                return null;
            }

            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return null;
            }

            host = host.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            if (("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443)) {
                port = -1;
            }

            String path = uri.getRawPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }

            String query = normalizeQuery(uri.getRawQuery());
            StringBuilder normalized = new StringBuilder();
            normalized.append(scheme).append("://").append(host);
            if (port != -1) {
                normalized.append(":").append(port);
            }
            normalized.append(path);
            if (query != null && !query.isEmpty()) {
                normalized.append("?").append(query);
            }
            return normalized.toString();
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isInScope(String candidateUrl, String baseUrl) {
        String candidate = normalizeUrl(candidateUrl);
        String base = normalizeUrl(baseUrl);
        if (candidate == null || base == null) {
            return false;
        }
        return isInScopeNormalized(candidate, base);
    }

    static String contentHash(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalizeContent(content).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static List<String> scopedLinks(List<String> rawLinks, String normalizedBaseUrl) {
        Set<String> normalizedLinks = new LinkedHashSet<String>();
        for (String rawLink : rawLinks) {
            String normalized = normalizeUrl(rawLink);
            if (normalized != null && isInScopeNormalized(normalized, normalizedBaseUrl)) {
                normalizedLinks.add(normalized);
            }
        }
        return new ArrayList<String>(normalizedLinks);
    }

    private static boolean isInScopeNormalized(String candidate, String normalizedBaseUrl) {
        URI candidateUri = URI.create(candidate);
        URI baseUri = URI.create(normalizedBaseUrl);

        if (!candidateUri.getScheme().equals(baseUri.getScheme())) {
            return false;
        }
        if (!candidateUri.getHost().equals(baseUri.getHost())) {
            return false;
        }
        if (candidateUri.getPort() != baseUri.getPort()) {
            return false;
        }

        String basePath = baseUri.getPath();
        String candidatePath = candidateUri.getPath();
        if (basePath == null || basePath.isEmpty()) {
            basePath = "/";
        }
        if (candidatePath == null || candidatePath.isEmpty()) {
            candidatePath = "/";
        }

        if ("/".equals(basePath)) {
            return true;
        }
        if (basePath.endsWith("/")) {
            return candidatePath.startsWith(basePath);
        }
        return candidatePath.equals(basePath) || candidatePath.startsWith(basePath + "/");
    }

    private static String normalizeQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.trim().isEmpty()) {
            return null;
        }

        List<String> kept = new ArrayList<String>();
        String[] parts = rawQuery.split("&");
        for (String part : parts) {
            if (!part.trim().isEmpty() && !isTrackingParam(part)) {
                kept.add(part);
            }
        }

        if (kept.isEmpty()) {
            return null;
        }

        String[] sorted = kept.toArray(new String[kept.size()]);
        Arrays.sort(sorted);
        return join(sorted, "&");
    }

    private static boolean isTrackingParam(String rawPart) {
        String key = rawPart;
        int equals = rawPart.indexOf('=');
        if (equals >= 0) {
            key = rawPart.substring(0, equals);
        }
        key = key.toLowerCase(Locale.ROOT);
        return key.startsWith("utm_")
                || "fbclid".equals(key)
                || "gclid".equals(key)
                || "mc_cid".equals(key)
                || "mc_eid".equals(key);
    }

    private static String join(String[] values, String delimiter) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                builder.append(delimiter);
            }
            builder.append(values[i]);
        }
        return builder.toString();
    }

    private static String normalizeContent(String content) {
        if (content == null) {
            return "";
        }
        return content.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private static String createRunId() {
        return new SimpleDateFormat("yyyyMMddHHmmss").format(new Date())
                + "-"
                + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String nowIsoUtc() {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        formatter.setTimeZone(TimeZone.getTimeZone("UTC"));
        return formatter.format(new Date());
    }

    private static class QueueEntry {
        private final String url;
        private final int depth;

        private QueueEntry(String url, int depth) {
            this.url = url;
            this.depth = depth;
        }
    }
}
