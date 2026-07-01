package com.crawlerengine;

public class SearchResult {
    private String url;
    private String title;
    private String snippet;
    private double score;
    private double lexicalScore;
    private double pageRank;
    private int termMatches;

    public SearchResult() {
    }

    public SearchResult(
            String url,
            String title,
            String snippet,
            double score,
            double lexicalScore,
            double pageRank,
            int termMatches) {
        this.url = url;
        this.title = title;
        this.snippet = snippet;
        this.score = score;
        this.lexicalScore = lexicalScore;
        this.pageRank = pageRank;
        this.termMatches = termMatches;
    }

    public String getUrl() {
        return url;
    }

    public String getTitle() {
        return title;
    }

    public String getSnippet() {
        return snippet;
    }

    public double getScore() {
        return score;
    }

    public double getLexicalScore() {
        return lexicalScore;
    }

    public double getPageRank() {
        return pageRank;
    }

    public int getTermMatches() {
        return termMatches;
    }
}
