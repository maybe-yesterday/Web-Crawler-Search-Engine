package com.crawlerengine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public class CrawlStore {
    private final Path root;
    private final Gson gson;

    public CrawlStore() {
        this(Paths.get(System.getProperty("crawler.dataDir", "data/runs")));
    }

    public CrawlStore(Path root) {
        this.root = root;
        this.gson = new GsonBuilder().setPrettyPrinting().create();
    }

    public synchronized CrawlRun save(CrawlRun run) throws IOException {
        Files.createDirectories(directoryFor(run.getNormalizedBaseUrl()));
        Path target = directoryFor(run.getNormalizedBaseUrl()).resolve(run.getId() + ".json");
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            gson.toJson(run, writer);
        }
        return run;
    }

    public Optional<CrawlRun> latestFor(String baseUrl) throws IOException {
        List<CrawlRun> runs = listRunsForBase(baseUrl);
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(runs.get(0));
    }

    public List<CrawlRunSummary> listSummaries(String baseUrl) throws IOException {
        List<CrawlRunSummary> summaries = new ArrayList<CrawlRunSummary>();
        for (CrawlRun run : listRunsForBase(baseUrl)) {
            summaries.add(CrawlRunSummary.from(run));
        }
        return summaries;
    }

    public List<CrawlRunSummary> listAllSummaries() throws IOException {
        List<CrawlRun> runs = new ArrayList<CrawlRun>();
        if (!Files.exists(root)) {
            return Collections.emptyList();
        }

        try (Stream<Path> directories = Files.list(root)) {
            for (Path directory : iterable(directories)) {
                if (!Files.isDirectory(directory)) {
                    continue;
                }
                try (Stream<Path> files = Files.list(directory)) {
                    for (Path file : iterable(files)) {
                        if (file.getFileName().toString().endsWith(".json")) {
                            CrawlRun run = readRun(file);
                            if (run != null) {
                                runs.add(run);
                            }
                        }
                    }
                }
            }
        }

        sortNewestFirst(runs);
        List<CrawlRunSummary> summaries = new ArrayList<CrawlRunSummary>();
        for (CrawlRun run : runs) {
            summaries.add(CrawlRunSummary.from(run));
        }
        return summaries;
    }

    public Path getRoot() {
        return root;
    }

    private List<CrawlRun> listRunsForBase(String baseUrl) throws IOException {
        String normalizedBaseUrl = WebCrawler.normalizeUrl(baseUrl);
        if (normalizedBaseUrl == null) {
            return Collections.emptyList();
        }

        Path directory = directoryFor(normalizedBaseUrl);
        if (!Files.exists(directory)) {
            return Collections.emptyList();
        }

        List<CrawlRun> runs = new ArrayList<CrawlRun>();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : iterable(files)) {
                if (file.getFileName().toString().endsWith(".json")) {
                    CrawlRun run = readRun(file);
                    if (run != null) {
                        runs.add(run);
                    }
                }
            }
        }

        sortNewestFirst(runs);
        return runs;
    }

    private CrawlRun readRun(Path file) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return gson.fromJson(reader, CrawlRun.class);
        }
    }

    private Path directoryFor(String normalizedBaseUrl) {
        return root.resolve(WebCrawler.contentHash(normalizedBaseUrl).substring(0, 16));
    }

    private static void sortNewestFirst(List<CrawlRun> runs) {
        Collections.sort(runs, new Comparator<CrawlRun>() {
            public int compare(CrawlRun left, CrawlRun right) {
                return right.getCreatedAt().compareTo(left.getCreatedAt());
            }
        });
    }

    private static <T> Iterable<T> iterable(final Stream<T> stream) {
        return stream::iterator;
    }
}
