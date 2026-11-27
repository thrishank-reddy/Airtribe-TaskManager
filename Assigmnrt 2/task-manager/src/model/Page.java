package model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Page {
    private final List<Task> items;
    private final int page, pageSize, totalItems, totalPages;

    public Page(List<Task> items, int page, int pageSize, int totalItems, int totalPages) {
        this.items = items;
        this.page = page;
        this.pageSize = pageSize;
        this.totalItems = totalItems;
        this.totalPages = totalPages;
    }
    public List<Task> getItems() { return items; }

    public Map<String, Object> toMap() {
        List<Object> list = new ArrayList<>();
        for (Task t : items) list.add(t.toMap());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("items", list);
        m.put("page", page);
        m.put("pageSize", pageSize);
        m.put("totalItems", totalItems);
        m.put("totalPages", totalPages);
        return m;
    }
}
