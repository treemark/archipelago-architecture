package com.archipelago.pagination.example.shell;

import com.archipelago.core.jpa.mapper.JpaPaginationMapper;
import com.archipelago.core.jpa.specification.ColumnResolver;
import com.archipelago.core.pagination.mapper.PaginationMapper;
import com.archipelago.core.pagination.model.PaginationRequest;
import com.archipelago.core.pagination.model.PaginationResponse;
import com.archipelago.pagination.example.domain.SeaShell;
import com.archipelago.pagination.example.domain.SeaShellRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;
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
 *
 * <p>The {@code @Transactional(readOnly = true)} annotation
 * establishes a service-tier transaction for the JPA query.
 * Without it, Spring's open-session-in-view machinery would handle
 * the request (which is disabled in {@code application.yml} for
 * this very reason) and the {@code Specification} composition
 * would fail at runtime. Read-only is correct: the controller
 * never writes.
 */
@RestController
@RequestMapping("/api/seashell")
@Tag(name = "seashell", description = "Paginated sea shell lookup")
public class ShellPaginationController {

    @Autowired
    SeaShellRepository seaShellRepository;

    /**
     * Resolver is stateless and cheap to construct, so the
     * controller instantiates one per request. Future sessions
     * that need Spring-injected collaborators can promote this
     * to a {@code @Component}.
     */
    private final ColumnResolver<SeaShell> resolver = new ShellRowColumnResolver();

    @PostMapping("/page")
    @Transactional(readOnly = true)
    @Operation(summary = "Page of sea shells joined to their parent beach, sorted, paged, and filtered server-side")
    public PaginationResponse<ShellRow> postPage(@RequestBody PaginationRequest request) {
        Pageable pageable = PaginationMapper.toPageable(request);
        Specification<SeaShell> spec = JpaPaginationMapper.toSpecification(
            request.getFilterCriteria(), request.getSearchText(), resolver, SeaShell.class);
        // findAll(spec, pageable) returns Page<SeaShell>; the
        // count is correct because JpaSpecificationExecutor
        // composes the spec into the count query automatically.
        // We then map the entity page to a flat ShellRow
        // projection page in-memory. The @Transactional(readOnly
        // = true) keeps the Hibernate session open across the
        // mapping step so the lazy-loaded beach association can
        // be resolved (SeaShell.beach is @ManyToOne(LAZY)).
        Page<SeaShell> entityPage = seaShellRepository.findAll(spec, pageable);
        Page<ShellRow> rowPage = entityPage.map(shell ->
            new ShellRow(
                shell.getId(),
                shell.getBeach().getName(),
                shell.getSpecies(),
                shell.getColor(),
                shell.getSize(),
                shell.getDiscoveredOn()));
        PaginationResponse<ShellRow> response = JpaPaginationMapper.toResponse(rowPage);
        // JpaPaginationMapper intentionally does not set `start` (the
        // request is not in scope there); the controller fills it in
        // so the wire response includes the offset the client asked
        // for. The UI can use this to scroll-anchor without a second
        // round-trip.
        response.setStart(request.getStart());
        return response;
    }
}
