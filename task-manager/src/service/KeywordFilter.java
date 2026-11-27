package service;

import model.Task;

/** Case-insensitive search in title and description. */
public class KeywordFilter implements TaskFilter {
    private final String keyword;
    public KeywordFilter(String keyword) { this.keyword = keyword == null ? "" : keyword.trim().toLowerCase(); }
    @Override public boolean matches(Task t) {
        return keyword.isEmpty()
                || t.getTitle().toLowerCase().contains(keyword)
                || t.getDescription().toLowerCase().contains(keyword);
    }
}
