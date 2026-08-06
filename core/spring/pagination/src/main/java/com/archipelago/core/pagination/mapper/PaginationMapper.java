package com.archipelago.core.pagination.mapper;

import com.archipelago.core.pagination.exception.PaginationValidationException;
import com.archipelago.core.pagination.model.PaginationRequest;
import com.archipelago.core.pagination.model.PaginationResponse;
import com.archipelago.core.pagination.model.SortBy;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.ArrayList;
import java.util.List;

/**
 * Converts between the framework's wire contract ({@link PaginationRequest},
 * {@link PaginationResponse}) and Spring Data's persistence-side types
 * ({@link Pageable}, plain lists).
 *
 * <p>JPA-agnostic by design: this class never imports
 * {@code jakarta.persistence} or {@code org.springframework.data.domain.Page}.
 * Adapting a JPA {@code Page<T>} into a {@link PaginationResponse} is the
 * caller's job (one line: {@code new PaginationResponse<>(page.getContent(),
 * page.getTotalElements())}) so this module does not need to know about JPA
 * and can be consumed by any non-JPA Spring service.
 */
public final class PaginationMapper {

    private PaginationMapper() {
    }

    /**
     * Convert a {@link PaginationRequest} into a Spring Data {@link Pageable}.
     *
     * <p>The framework's {@code start} is an offset (zero-based row index),
     * not a page index, so the page index is derived as
     * {@code start / pageSize}. A {@code start} that does not align to
     * {@code pageSize} (e.g. start=15, pageSize=10) rounds <i>down</i> —
     * matching the semantics of "give me the page that contains row 15".
     *
     * <p>Sort entries are mapped in order; an empty or null {@code sortBy}
     * produces an unsorted {@link Pageable}. Unknown column names are
     * passed through to the underlying repository, which will fail loudly
     * at query time — intentionally not silently dropped.
     *
     * @throws PaginationValidationException if {@code pageSize <= 0} or
     *         {@code start < 0}.
     */
    public static Pageable toPageable(PaginationRequest request) {
        if (request == null) {
            throw new PaginationValidationException("PaginationRequest must not be null");
        }
        if (request.getPageSize() <= 0) {
            throw new PaginationValidationException(
                "pageSize must be > 0 (was " + request.getPageSize() + ")");
        }
        if (request.getStart() < 0) {
            throw new PaginationValidationException(
                "start must be >= 0 (was " + request.getStart() + ")");
        }

        int pageIndex = (int) (request.getStart() / request.getPageSize());
        Sort sort = toSort(request.getSortBy());
        return PageRequest.of(pageIndex, request.getPageSize(), sort);
    }

    /**
     * Build a {@link Sort} from the request's sort entries. A null or empty
     * list yields {@link Sort#unsorted()}.
     */
    private static Sort toSort(List<SortBy> sortBy) {
        if (sortBy == null || sortBy.isEmpty()) {
            return Sort.unsorted();
        }
        List<Sort.Order> orders = new ArrayList<>(sortBy.size());
        for (SortBy entry : sortBy) {
            Sort.Order order = entry.isAscending()
                ? Sort.Order.asc(entry.getColumnName())
                : Sort.Order.desc(entry.getColumnName());
            orders.add(order);
        }
        return Sort.by(orders);
    }

    /**
     * Build a {@link PaginationResponse} from an in-memory list of items
     * and an externally-computed total count. Use this when the query source
     * is not a JPA {@code Page} (e.g. a hand-rolled query, a remote call,
     * or a test fixture).
     */
    public static <T> PaginationResponse<T> toResponse(List<T> items, long totalCount) {
        PaginationResponse<T> response = new PaginationResponse<>();
        response.setItems(items);
        response.setTotalCount(totalCount);
        return response;
    }
}
