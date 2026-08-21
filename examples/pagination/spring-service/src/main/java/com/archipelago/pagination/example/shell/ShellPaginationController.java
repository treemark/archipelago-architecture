package com.archipelago.pagination.example.shell;

import com.archipelago.core.jpa.mapper.JpaPaginationMapper;
import com.archipelago.core.pagination.mapper.PaginationMapper;
import com.archipelago.core.pagination.model.PaginationRequest;
import com.archipelago.core.pagination.model.PaginationResponse;
import com.archipelago.pagination.example.domain.SeaShellRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * BFF controller for the paginated {@code SeaShell} table. Wires the
 * framework's JPA-agnostic {@link PaginationRequest} /
 * {@link PaginationResponse} contract to the example's JPA
 * repository, returning flat {@link ShellRow} projections of
 * {@code SeaShell} joined to its parent {@code Beach}.
 *
 * <p>Endpoint: {@code POST /api/seashell/page} with a
 * {@code PaginationRequest} JSON body. The {@code POST} + body
 * shape is intentional — {@code filterCriteria} arrays ship cleanly
 * as JSON, and the framework's wire contract is identical across
 * every paginated endpoint in the archipelago.
 */
@RestController
@RequestMapping("/api/seashell")
@Tag(name = "seashell", description = "Paginated sea shell lookup")
public class ShellPaginationController {

    @Autowired
    SeaShellRepository seaShellRepository;

    @PostMapping("/page")
    @Operation(summary = "Page of sea shells joined to their parent beach, sorted and paged server-side")
    public PaginationResponse<ShellRow> postPage(@RequestBody PaginationRequest request) {
        Pageable pageable = PaginationMapper.toPageable(request);
        Page<ShellRow> page = seaShellRepository.findPage(pageable);
        PaginationResponse<ShellRow> response = JpaPaginationMapper.toResponse(page);
        // JpaPaginationMapper intentionally does not set `start` (the
        // request is not in scope there); the controller fills it in
        // so the wire response includes the offset the client asked
        // for. The UI can use this to scroll-anchor without a second
        // round-trip.
        response.setStart(request.getStart());
        return response;
    }
}
