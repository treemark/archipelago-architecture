package com.archipelago.core.jpa.mapper;

import com.archipelago.core.pagination.model.PaginationResponse;
import org.springframework.data.domain.Page;

/**
 * JPA-aware adapter for {@link PaginationResponse}.
 *
 * <p>Replaces the "one-liner in the caller" footnote that previously
 * lived in {@code core/spring/pagination/README.md}:
 *
 * <pre>{@code
 * // Old:
 * Page<SeaShellRow> page = seaShellRepository.findPage(pageable);
 * return new PaginationResponse<>(page.getContent(), page.getTotalElements());
 *
 * // New:
 * return JpaPaginationMapper.toResponse(seaShellRepository.findPage(pageable));
 * }</pre>
 *
 * <p>Centralising the adapter in the JPA lib (rather than in the
 * pagination lib) keeps {@code core:spring:pagination}
 * JPA-agnostic — the pagination lib never imports
 * {@code org.springframework.data.domain.Page}.
 *
 * <p>The {@code Pageable} → {@code PaginationRequest} direction is
 * intentionally NOT mirrored here. {@code PaginationMapper.toPageable}
 * (in the pagination lib) already does the conversion the other way
 * without needing any JPA types; the JPA side just consumes the
 * resulting {@code Pageable} as-is.
 */
public final class JpaPaginationMapper {

    private JpaPaginationMapper() {
        // Utility class — no instances.
    }

    /**
     * Adapt a Spring Data {@link Page} to a framework
     * {@link PaginationResponse}.
     *
     * @param page the page returned by a Spring Data repository call
     * @return a {@link PaginationResponse} whose {@code items} are
     *         {@code page.getContent()} and whose {@code totalCount}
     *         is {@code page.getTotalElements()}
     * @throws NullPointerException if {@code page} is null
     */
    public static <T> PaginationResponse<T> toResponse(Page<T> page) {
        if (page == null) {
            throw new NullPointerException("page must not be null");
        }
        // PaginationResponse is a @Data class with no all-args constructor
        // (Lombok's @Data does not generate one when the fields are
        // non-final). Use the no-args ctor + setters.
        PaginationResponse<T> response = new PaginationResponse<>();
        response.setItems(page.getContent());
        response.setTotalCount(page.getTotalElements());
        return response;
    }
}
