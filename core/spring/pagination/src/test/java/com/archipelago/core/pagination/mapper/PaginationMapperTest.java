package com.archipelago.core.pagination.mapper;

import com.archipelago.core.pagination.exception.PaginationValidationException;
import com.archipelago.core.pagination.model.PaginationRequest;
import com.archipelago.core.pagination.model.PaginationResponse;
import com.archipelago.core.pagination.model.SortBy;
import org.junit.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Unit tests for {@link PaginationMapper}. No Spring context is needed —
 * the mapper is a pure function of its inputs.
 */
public class PaginationMapperTest {

    @Test
    public void toPageable_mapsStartAndPageSize() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(20);
        req.setPageSize(10);

        Pageable pageable = PaginationMapper.toPageable(req);

        assertEquals(2, pageable.getPageNumber());
        assertEquals(10, pageable.getPageSize());
    }

    @Test
    public void toPageable_roundsUnalignedStartDown() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(15);
        req.setPageSize(10);

        Pageable pageable = PaginationMapper.toPageable(req);

        // 15 / 10 = 1 (integer floor) -> second page, index 1
        assertEquals(1, pageable.getPageNumber());
    }

    @Test
    public void toPageable_acceptsZeroStart() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(0);
        req.setPageSize(25);

        Pageable pageable = PaginationMapper.toPageable(req);

        assertEquals(0, pageable.getPageNumber());
        assertEquals(25, pageable.getPageSize());
    }

    @Test
    public void toPageable_mapsSingleAscendingSort() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(0);
        req.setPageSize(10);
        req.setSortBy(List.of(new SortBy("species", true)));

        Pageable pageable = PaginationMapper.toPageable(req);

        Sort.Order order = pageable.getSort().getOrderFor("species");
        assertEquals("species", order.getProperty());
        assertTrue(order.isAscending());
    }

    @Test
    public void toPageable_mapsMultiColumnSortPreservingOrder() {
        SortBy first  = new SortBy("region", true);
        SortBy second = new SortBy("name", false);
        PaginationRequest req = new PaginationRequest();
        req.setStart(0);
        req.setPageSize(10);
        req.setSortBy(List.of(first, second));

        Pageable pageable = PaginationMapper.toPageable(req);

        List<Sort.Order> orders = pageable.getSort().toList();
        assertEquals(2, orders.size());
        assertEquals("region", orders.get(0).getProperty());
        assertTrue(orders.get(0).isAscending());
        assertEquals("name", orders.get(1).getProperty());
        assertTrue(!orders.get(1).isAscending());
    }

    @Test
    public void toPageable_nullSortByProducesUnsorted() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(0);
        req.setPageSize(10);
        req.setSortBy(null);

        Pageable pageable = PaginationMapper.toPageable(req);

        assertTrue(!pageable.getSort().isSorted());
    }

    @Test
    public void toPageable_emptySortByProducesUnsorted() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(0);
        req.setPageSize(10);
        req.setSortBy(List.of());

        Pageable pageable = PaginationMapper.toPageable(req);

        assertTrue(!pageable.getSort().isSorted());
    }

    @Test
    public void toPageable_rejectsNullRequest() {
        try {
            PaginationMapper.toPageable(null);
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            // pass
        }
    }

    @Test
    public void toPageable_rejectsZeroPageSize() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(0);
        req.setPageSize(0);
        try {
            PaginationMapper.toPageable(req);
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            // pass
        }
    }

    @Test
    public void toPageable_rejectsNegativePageSize() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(0);
        req.setPageSize(-5);
        try {
            PaginationMapper.toPageable(req);
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            // pass
        }
    }

    @Test
    public void toPageable_rejectsNegativeStart() {
        PaginationRequest req = new PaginationRequest();
        req.setStart(-1);
        req.setPageSize(10);
        try {
            PaginationMapper.toPageable(req);
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            // pass
        }
    }

    @Test
    public void toResponse_buildsEnvelopeWithItemsAndTotalCount() {
        List<String> items = List.of("a", "b", "c");
        PaginationResponse<String> response = PaginationMapper.toResponse(items, 42L);

        assertEquals(items, response.getItems());
        assertEquals(42L, response.getTotalCount());
    }
}
