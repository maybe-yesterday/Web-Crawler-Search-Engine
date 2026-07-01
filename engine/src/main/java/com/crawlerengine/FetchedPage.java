package com.crawlerengine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class FetchedPage {
    private final String url;
    private final String title;
    private final String text;
    private final List<String> outgoingLinks;

    public FetchedPage(String url, String title, String text, List<String> outgoingLinks) {
        this.url = url;
        this.title = title == null ? "" : title;
        this.text = text == null ? "" : text;
        this.outgoingLinks = new ArrayList<String>(outgoingLinks == null
                ? Collections.<String>emptyList()
                : outgoingLinks);
    }

    public String getUrl() {
        return url;
    }

    public String getTitle() {
        return title;
    }

    public String getText() {
        return text;
    }

    public List<String> getOutgoingLinks() {
        return Collections.unmodifiableList(outgoingLinks);
    }
}
