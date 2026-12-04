package com.flowforge.etl.application.query;

import java.util.List;

/** One page of results, numbered from zero. */
public record Page<T>(List<T> items, int page, int size, long totalItems) {

    public Page {
        items = List.copyOf(items);
        if (page < 0 || size < 1 || totalItems < 0) {
            throw new IllegalArgumentException("Invalid page");
        }
    }

    public long totalPages() {
        return (totalItems + size - 1) / size;
    }
}
