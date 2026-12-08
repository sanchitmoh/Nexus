package com.nexus.query.dto.pagination;

import java.util.List;
import java.util.Map;

/**
 * Generic paginated response wrapper with HATEOAS links.
 *
 * @param <T> the type of data items in the response
 */
public record PaginatedResponse<T>(
        List<T> data,
        PaginationInfo pagination,
        Map<String, String> _links
) {
}
