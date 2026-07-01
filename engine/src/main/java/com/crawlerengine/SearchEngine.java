package com.crawlerengine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SearchEngine {
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[a-z0-9]+");
    private static final double DAMPING = 0.85;
    private static final int PAGERANK_ITERATIONS = 30;

    private final CrawlRun run;
    private final Map<String, Double> pageRanks;

    public SearchEngine(CrawlRun run) {
        this.run = run;
        this.pageRanks = computePageRank(run);
    }

    public List<SearchResult> search(String query, int limit) {
        int resultLimit = Math.max(1, limit);
        List<String> queryTokens = uniqueTokens(query);
        if (run == null || run.getPages().isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, Map<String, Integer>> termFrequencies = new HashMap<String, Map<String, Integer>>();
        Map<String, Integer> documentFrequencies = new HashMap<String, Integer>();
        Map<String, Integer> documentLengths = new HashMap<String, Integer>();
        indexPages(termFrequencies, documentFrequencies, documentLengths);

        double maxPageRank = 0.0;
        for (double rank : pageRanks.values()) {
            maxPageRank = Math.max(maxPageRank, rank);
        }
        if (maxPageRank == 0.0) {
            maxPageRank = 1.0;
        }

        List<SearchResult> results = new ArrayList<SearchResult>();
        for (PageRecord page : run.getPages()) {
            double lexicalScore = lexicalScore(
                    page,
                    queryTokens,
                    termFrequencies,
                    documentFrequencies,
                    documentLengths);
            double pageRank = valueOrZero(pageRanks.get(page.getUrl()));
            double normalizedPageRank = pageRank / maxPageRank;

            if (queryTokens.isEmpty() || lexicalScore > 0.0) {
                double score = queryTokens.isEmpty()
                        ? normalizedPageRank
                        : lexicalScore + (0.25 * normalizedPageRank);
                results.add(new SearchResult(
                        page.getUrl(),
                        page.getTitle(),
                        snippet(page.getText(), queryTokens),
                        round(score),
                        round(lexicalScore),
                        round(pageRank),
                        matchedTermCount(page, queryTokens, termFrequencies)));
            }
        }

        Collections.sort(results, new Comparator<SearchResult>() {
            public int compare(SearchResult left, SearchResult right) {
                int byScore = Double.compare(right.getScore(), left.getScore());
                if (byScore != 0) {
                    return byScore;
                }
                int byRank = Double.compare(right.getPageRank(), left.getPageRank());
                if (byRank != 0) {
                    return byRank;
                }
                return left.getTitle().compareToIgnoreCase(right.getTitle());
            }
        });

        if (results.size() <= resultLimit) {
            return results;
        }
        return new ArrayList<SearchResult>(results.subList(0, resultLimit));
    }

    public Map<String, Double> getPageRanks() {
        return Collections.unmodifiableMap(pageRanks);
    }

    static Map<String, Double> computePageRank(CrawlRun run) {
        Map<String, PageRecord> pagesByUrl = new LinkedHashMap<String, PageRecord>();
        if (run == null) {
            return Collections.emptyMap();
        }
        for (PageRecord page : run.getPages()) {
            pagesByUrl.put(page.getUrl(), page);
        }

        int pageCount = pagesByUrl.size();
        if (pageCount == 0) {
            return Collections.emptyMap();
        }

        Map<String, Double> ranks = new LinkedHashMap<String, Double>();
        double initialRank = 1.0 / pageCount;
        for (String url : pagesByUrl.keySet()) {
            ranks.put(url, initialRank);
        }

        for (int i = 0; i < PAGERANK_ITERATIONS; i++) {
            Map<String, Double> nextRanks = new LinkedHashMap<String, Double>();
            for (String url : pagesByUrl.keySet()) {
                nextRanks.put(url, (1.0 - DAMPING) / pageCount);
            }

            for (PageRecord page : pagesByUrl.values()) {
                double rank = valueOrZero(ranks.get(page.getUrl()));
                Set<String> outgoing = outgoingPages(page, pagesByUrl.keySet());

                if (outgoing.isEmpty()) {
                    double share = (DAMPING * rank) / pageCount;
                    for (String target : pagesByUrl.keySet()) {
                        nextRanks.put(target, nextRanks.get(target) + share);
                    }
                } else {
                    double share = (DAMPING * rank) / outgoing.size();
                    for (String target : outgoing) {
                        nextRanks.put(target, nextRanks.get(target) + share);
                    }
                }
            }

            ranks = nextRanks;
        }

        return ranks;
    }

    private void indexPages(
            Map<String, Map<String, Integer>> termFrequencies,
            Map<String, Integer> documentFrequencies,
            Map<String, Integer> documentLengths) {
        for (PageRecord page : run.getPages()) {
            List<String> tokens = tokenize(page.getTitle() + " " + page.getText());
            Map<String, Integer> counts = new HashMap<String, Integer>();
            Set<String> seenInDocument = new HashSet<String>();
            for (String token : tokens) {
                increment(counts, token);
                seenInDocument.add(token);
            }

            termFrequencies.put(page.getUrl(), counts);
            documentLengths.put(page.getUrl(), Math.max(1, tokens.size()));
            for (String token : seenInDocument) {
                increment(documentFrequencies, token);
            }
        }
    }

    private double lexicalScore(
            PageRecord page,
            List<String> queryTokens,
            Map<String, Map<String, Integer>> termFrequencies,
            Map<String, Integer> documentFrequencies,
            Map<String, Integer> documentLengths) {
        if (queryTokens.isEmpty()) {
            return 0.0;
        }

        Map<String, Integer> pageTerms = termFrequencies.get(page.getUrl());
        int documentLength = documentLengths.get(page.getUrl());
        int pageCount = Math.max(1, run.getPageCount());
        List<String> titleTokens = tokenize(page.getTitle());
        String loweredUrl = page.getUrl().toLowerCase(Locale.ROOT);

        double score = 0.0;
        int matched = 0;
        for (String token : queryTokens) {
            int termCount = count(pageTerms, token);
            int titleCount = count(titleTokens, token);
            boolean urlMatch = loweredUrl.contains(token);

            if (termCount > 0 || titleCount > 0 || urlMatch) {
                matched++;
            }

            int documentFrequency = Math.max(0, count(documentFrequencies, token));
            double idf = Math.log(1.0 + ((double) pageCount + 1.0) / (documentFrequency + 1.0)) + 1.0;
            double normalizedTf = termCount / Math.sqrt(documentLength);
            double titleBoost = titleCount * 2.25;
            double urlBoost = urlMatch ? 0.35 : 0.0;
            score += (normalizedTf + titleBoost + urlBoost) * idf;
        }

        if (matched == 0) {
            return 0.0;
        }

        double coverage = (double) matched / queryTokens.size();
        return score * (0.65 + coverage);
    }

    private int matchedTermCount(
            PageRecord page,
            List<String> queryTokens,
            Map<String, Map<String, Integer>> termFrequencies) {
        if (queryTokens.isEmpty()) {
            return 0;
        }

        Map<String, Integer> pageTerms = termFrequencies.get(page.getUrl());
        List<String> titleTokens = tokenize(page.getTitle());
        String loweredUrl = page.getUrl().toLowerCase(Locale.ROOT);

        int matched = 0;
        for (String token : queryTokens) {
            if (count(pageTerms, token) > 0 || count(titleTokens, token) > 0 || loweredUrl.contains(token)) {
                matched++;
            }
        }
        return matched;
    }

    private static Set<String> outgoingPages(PageRecord page, Set<String> crawledUrls) {
        Set<String> outgoing = new LinkedHashSet<String>();
        for (String link : page.getOutgoingLinks()) {
            if (crawledUrls.contains(link) && !link.equals(page.getUrl())) {
                outgoing.add(link);
            }
        }
        return outgoing;
    }

    private static List<String> uniqueTokens(String text) {
        return new ArrayList<String>(new LinkedHashSet<String>(tokenize(text)));
    }

    private static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<String>();
        if (text == null) {
            return tokens;
        }

        Matcher matcher = TOKEN_PATTERN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return tokens;
    }

    private static String snippet(String text, List<String> queryTokens) {
        String compact = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (compact.isEmpty()) {
            return "";
        }

        int matchIndex = -1;
        String lowered = compact.toLowerCase(Locale.ROOT);
        for (String token : queryTokens) {
            matchIndex = lowered.indexOf(token);
            if (matchIndex >= 0) {
                break;
            }
        }

        if (matchIndex < 0) {
            matchIndex = 0;
        }

        int start = Math.max(0, matchIndex - 80);
        int end = Math.min(compact.length(), matchIndex + 220);
        String snippet = compact.substring(start, end);
        if (start > 0) {
            snippet = "..." + snippet;
        }
        if (end < compact.length()) {
            snippet = snippet + "...";
        }
        return snippet;
    }

    private static void increment(Map<String, Integer> map, String key) {
        map.put(key, count(map, key) + 1);
    }

    private static int count(Map<String, Integer> map, String key) {
        if (map == null || !map.containsKey(key)) {
            return 0;
        }
        return map.get(key);
    }

    private static int count(List<String> values, String key) {
        int total = 0;
        for (String value : values) {
            if (value.equals(key)) {
                total++;
            }
        }
        return total;
    }

    private static double valueOrZero(Double value) {
        return value == null ? 0.0 : value.doubleValue();
    }

    private static double round(double value) {
        return Math.round(value * 100000.0) / 100000.0;
    }
}
