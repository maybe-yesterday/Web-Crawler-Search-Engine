package com.crawlerengine;

import java.io.IOException;

public interface PageFetcher {
    FetchedPage fetch(String url, int timeoutMillis) throws IOException;
}
