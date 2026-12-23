package com.julnow.auth.model.dto.response;

import java.util.List;

// Every list endpoint with paging answers in this shape, page starts at 0
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalItems,
        long totalPages) {

    public static <T> PageResponse<T> of(List<T> items, int page, int size, long totalItems) {
        long totalPages = (totalItems + size - 1) / size;
        return new PageResponse<>(items, page, size, totalItems, totalPages);
    }
}
