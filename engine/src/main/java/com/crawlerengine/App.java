package com.crawlerengine;

/*
 * Starting: cd engine
 * Run: mvn exec:java
 * API: http://localhost:8080
 * Frontend: cd ../frontend && npm run dev
 */
public class App {
    public static void main(String[] args) throws Exception {
        int port = 8080;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }

        CrawlerServer server = new CrawlerServer();
        server.start(port);
        System.out.println("Crawler search API running at http://localhost:" + port);
        System.out.println("Start the React frontend from ../frontend with npm run dev.");
        System.out.println("Press Ctrl+C to stop.");
    }
}
