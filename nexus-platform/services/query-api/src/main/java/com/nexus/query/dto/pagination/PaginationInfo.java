package com.nexus.query.dto.pagination;

/**
 * Pagination metadata for cursor-based pagination.
 */
public record PaginationInfo(
        String cursor,
        int size,
        boolean hasMore
) {
}
