package io.github.election;

/** Daftar mesin pencari. */
enum Engine {
    GOOGLE("Google", "https://www.google.com/", "https://www.google.com/search?q="),
    BING("Bing", "https://www.bing.com/", "https://www.bing.com/search?q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/", "https://duckduckgo.com/?q="),
    BRAVE("Brave Search", "https://search.brave.com/", "https://search.brave.com/search?q="),
    YAHOO("Yahoo", "https://search.yahoo.com/", "https://search.yahoo.com/search?p=");

    final String label;
    final String home;
    final String search;

    Engine(String label, String home, String search) {
        this.label = label;
        this.home = home;
        this.search = search;
    }
}
