package com.crawlerengine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

public class JsoupPageFetcher implements PageFetcher {
    private static final String USER_AGENT = "CrawlerEngine/2.0 (+https://github.com/ming101266/Web-Crawler-Search-Engine)";

    public FetchedPage fetch(String url, int timeoutMillis) throws IOException {
        Connection.Response response = Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .timeout(timeoutMillis)
                .followRedirects(true)
                .ignoreHttpErrors(true)
                .execute();

        String contentType = response.contentType();
        if (response.statusCode() != 200 || contentType == null || !contentType.toLowerCase().contains("text/html")) {
            return null;
        }

        Document document = response.parse();
        Set<String> links = new LinkedHashSet<String>();
        for (Element link : document.select("a[href]")) {
            String href = link.absUrl("href");
            if (href != null && !href.trim().isEmpty()) {
                links.add(href);
            }
        }

        List<String> outgoingLinks = new ArrayList<String>(links);
        return new FetchedPage(url, document.title(), document.text(), outgoingLinks);
    }
}
