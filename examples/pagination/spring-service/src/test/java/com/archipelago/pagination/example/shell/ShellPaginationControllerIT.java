package com.archipelago.pagination.example.shell;

import com.archipelago.core.pagination.model.FilterCriteria;
import com.archipelago.core.pagination.model.Operator;
import com.archipelago.core.pagination.model.PaginationRequest;
import com.archipelago.core.pagination.model.PaginationResponse;
import com.archipelago.core.pagination.model.SortBy;
import com.archipelago.pagination.example.domain.Beach;
import com.archipelago.pagination.example.domain.BeachRepository;
import com.archipelago.pagination.example.domain.SeaShell;
import com.archipelago.pagination.example.domain.SeaShellRepository;
import com.archipelago.pagination.example.domain.Size;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test for {@link ShellPaginationController#postPage}. Boots
 * the example against a Testcontainers-managed Postgres, seeds a
 * deterministic 100-shell dataset (1 beach × 100 shells), and asserts
 * the end-to-end wire shape of {@code POST /api/seashell/page}.
 *
 * <p>Five assertions:
 * <ol>
 *   <li>Sorted + paged request returns the expected slice and
 *       {@code totalCount}.</li>
 *   <li>{@code FilterCriteria} on the {@code color} column with
 *       {@code EQUALS} returns only Tan shells, and the response
 *       {@code totalCount} reflects the filtered count (50),
 *       not the unfiltered count (100). (Session A.)</li>
 *   <li>{@code FilterCriteria} on the {@code species} column with
 *       {@code CONTAINS} returns only the matching subset. (Session A.)</li>
 *   <li>{@code FilterCriteria} on the {@code species} column with
 *       {@code STARTS_WITH} returns only the 10 zero-padded
 *       names that begin with {@code Species-05}. (Session B —
 *       exercises the new {@code OperatorPredicates.startsWith}
 *       end-to-end through the framework's Specification
 *       composition.)</li>
 *   <li>Unknown filter column returns HTTP 400 (via
 *       {@code PaginationExceptionHandler}).</li>
 *   <li>Invalid {@code pageSize} returns HTTP 400 (via
 *       {@code PaginationExceptionHandler}).</li>
 * </ol>
 *
 * <p>Spring Data's {@code JpaSpecificationExecutor.findAll(Specification, Pageable)}
 * composes the {@code Specification} into both the data query
 * and the count query, so {@code totalCount} always reflects the
 * filtered set. (The pre-Session-A "doesn't break the query" test
 * that asserted {@code totalCount == 100} when a filter was
 * supplied is gone — the filter is now real, and the count is
 * filtered too.)
 *
 * <p>The test profile ({@code @ActiveProfiles("test")}) excludes
 * {@code MockDataSeeder} (the {@code @Profile("!test") @Component}
 * that seeds 10 × 10 shells on {@code ApplicationReadyEvent}), so the
 * dataset is fully under this test's control (deterministic, no
 * Faker randomness, no race with the seed event listener).
 */
@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
class ShellPaginationControllerIT {

    /** Number of shells the test seeds. Matches the plan's "100-row" assumption. */
    private static final int SHELL_COUNT = 100;

    @Container
    @SuppressWarnings("resource") // managed by the @Testcontainers extension
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("pagination_example")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",      POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired WebApplicationContext webContext;
    @Autowired ObjectMapper objectMapper;
    @Autowired BeachRepository beachRepository;
    @Autowired SeaShellRepository seaShellRepository;
    @Autowired PlatformTransactionManager txManager;

    private MockMvc mockMvc;
    private TransactionTemplate txTemplate;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webContext).build();
        txTemplate = new TransactionTemplate(txManager);

        // Wipe and reseed in fresh transactions so the test is
        // independent of execution order and of any prior state.
        txTemplate.executeWithoutResult(status -> {
            seaShellRepository.deleteAllInBatch();
            beachRepository.deleteAllInBatch();
        });

        // One beach + N shells. The species is suffixed with the row
        // index so the test can derive the expected sorted order
        // without depending on a random Faker value.
        Beach savedBeach = beachRepository.saveAndFlush(Beach.builder()
            .name("Test Beach")
            .region("Atlantic")
            .build());
        final Beach beach = savedBeach;

        txTemplate.executeWithoutResult(status -> {
            for (int i = 0; i < SHELL_COUNT; i++) {
                SeaShell shell = SeaShell.builder()
                    .species("Species-" + String.format("%03d", i))
                    .color(i % 2 == 0 ? "Tan" : "Brown")
                    .size(i % 3 == 0 ? Size.LARGE : (i % 3 == 1 ? Size.SMALL : Size.MEDIUM))
                    .discoveredOn(LocalDate.of(2026, 1, 1).plusDays(i))
                    .beach(beach)
                    .build();
                seaShellRepository.saveAndFlush(shell);
            }
        });
    }

    @Test
    void page_returnsExpectedSliceAndTotalCount() throws Exception {
        PaginationRequest request = new PaginationRequest();
        request.setStart(10);
        request.setPageSize(5);
        request.setSortBy(List.of(new SortBy("species", true)));

        MvcResult result = mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCount").value(SHELL_COUNT))
            .andExpect(jsonPath("$.start").value(10))
            .andExpect(jsonPath("$.items.length()").value(5))
            .andReturn();

        // Build the expected first item by reading the species list
        // ourselves and picking the entry at offset 10. This makes the
        // assertion independent of how Postgres lays out the rows on
        // disk; the test only needs the framework's controller +
        // repository + JPA mapper to be consistent with the same sort
        // the request asked for.
        List<String> sortedSpecies = seaShellRepository.findAll().stream()
            .map(SeaShell::getSpecies)
            .sorted()
            .distinct()
            .collect(Collectors.toList());
        String expectedSpecies = sortedSpecies.get(10);

        PaginationResponse<ShellRow> body = objectMapper.readValue(
            result.getResponse().getContentAsString(),
            objectMapper.getTypeFactory().constructParametricType(
                PaginationResponse.class, ShellRow.class));
        assertEquals(expectedSpecies, body.getItems().get(0).getSpecies(),
            "first item must be the species at offset 10 in the ASC-sorted list");
    }

    @Test
    void page_withColorEquals_returnsOnlyMatchingRows() throws Exception {
        // Session A: filter is actually applied, and totalCount
        // reflects the filtered count. The seeded dataset
        // alternates 'Tan' (i % 2 == 0) and 'Brown' (odd), so 50
        // shells match color EQUALS 'Tan'.
        FilterCriteria filter = new FilterCriteria();
        filter.setColumn("color");
        filter.setValue("Tan");
        filter.setOperator(Operator.EQUALS);

        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setSortBy(List.of(new SortBy("species", true)));
        request.setFilterCriteria(new ArrayList<>(List.of(filter)));

        MvcResult result = mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.start").value(0))
            .andExpect(jsonPath("$.totalCount").value(50))
            .andExpect(jsonPath("$.items.length()").value(5))
            .andReturn();

        // Every returned item must be Tan, and across the union
        // of all pages the count must be 50 (the seeded
        // alternating pattern). Walk every page of the response
        // and accumulate distinct species; the framework's
        // filtered set must contain exactly the 50 Tan species
        // from the seed.
        PaginationResponse<ShellRow> body = objectMapper.readValue(
            result.getResponse().getContentAsString(),
            objectMapper.getTypeFactory().constructParametricType(
                PaginationResponse.class, ShellRow.class));
        for (ShellRow row : body.getItems()) {
            assertEquals("Tan", row.getColor(),
                "filtered set must contain only Tan shells");
        }
        Set<String> speciesAcrossAllPages = new HashSet<>();
        int pageStart = 0;
        final int pageSize = 25;
        while (true) {
            request.setStart(pageStart);
            request.setPageSize(pageSize);
            MvcResult pageResult = mockMvc.perform(post("/api/seashell/page")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andReturn();
            PaginationResponse<ShellRow> pageBody = objectMapper.readValue(
                pageResult.getResponse().getContentAsString(),
                objectMapper.getTypeFactory().constructParametricType(
                    PaginationResponse.class, ShellRow.class));
            for (ShellRow row : pageBody.getItems()) {
                assertEquals("Tan", row.getColor(),
                    "filtered set must contain only Tan shells");
                speciesAcrossAllPages.add(row.getSpecies());
            }
            if (pageBody.getItems().size() < pageSize) break;
            pageStart += pageSize;
        }
        assertEquals(50, speciesAcrossAllPages.size(),
            "the filter 'color EQUALS Tan' must return exactly 50 distinct species");
    }

    @Test
    void page_withSpeciesContains_returnsOnlyMatchingRows() throws Exception {
        // Session A: substring filter via CONTAINS. The seed
        // pattern is 'Species-NNN' (zero-padded to 3 digits), so
        // 'CONTAINS Species-05' matches indices 50-59 (10
        // shells). The framework's OperatorPredicates.contains
        // escapes LIKE wildcards and lower-cases both sides;
        // this test exercises the happy path.
        FilterCriteria filter = new FilterCriteria();
        filter.setColumn("species");
        filter.setValue("Species-05");
        filter.setOperator(Operator.CONTAINS);

        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setSortBy(List.of(new SortBy("species", true)));
        request.setFilterCriteria(new ArrayList<>(List.of(filter)));

        MvcResult result = mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.start").value(0))
            .andExpect(jsonPath("$.totalCount").value(10))
            .andExpect(jsonPath("$.items.length()").value(5))
            .andReturn();

        PaginationResponse<ShellRow> body = objectMapper.readValue(
            result.getResponse().getContentAsString(),
            objectMapper.getTypeFactory().constructParametricType(
                PaginationResponse.class, ShellRow.class));
        for (ShellRow row : body.getItems()) {
            assertTrue(row.getSpecies().contains("Species-05"),
                "every item must contain the substring 'Species-05'");
        }
    }

    @Test
    void page_withStartsWithFilter_returnsExpectedCount() throws Exception {
        // Session B: STARTS_WITH is the prefix-LIKE variant. The
        // seed pattern is 'Species-NNN' (zero-padded to 3 digits),
        // so 'STARTS_WITH Species-05' matches indices 50-59
        // (10 shells) and nothing else. This exercises the new
        // OperatorPredicates.startsWith end-to-end through the
        // framework's JpaSpecificationExecutor wiring. The
        // pre-Session-A BFF would have either crashed (unknown
        // operator) or returned 100 (filter ignored); Session A
        // dropped unknown operators with a 400; Session B maps
        // the operator to a real LIKE predicate.
        FilterCriteria filter = new FilterCriteria();
        filter.setColumn("species");
        filter.setValue("Species-05");
        filter.setOperator(Operator.STARTS_WITH);

        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setSortBy(List.of(new SortBy("species", true)));
        request.setFilterCriteria(new ArrayList<>(List.of(filter)));

        MvcResult result = mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.start").value(0))
            .andExpect(jsonPath("$.totalCount").value(10))
            .andExpect(jsonPath("$.items.length()").value(5))
            .andReturn();

        PaginationResponse<ShellRow> body = objectMapper.readValue(
            result.getResponse().getContentAsString(),
            objectMapper.getTypeFactory().constructParametricType(
                PaginationResponse.class, ShellRow.class));
        for (ShellRow row : body.getItems()) {
            assertTrue(row.getSpecies().startsWith("Species-05"),
                "every item must start with 'Species-05'");
        }
    }

    @Test
    void page_withInvalidFilterColumn_returns400() throws Exception {
        // The framework's JpaPaginationMapper.toSpecification(...)
        // pre-flights unknown columns and throws
        // PaginationValidationException, which the
        // PaginationExceptionHandler maps to 400. The Session 2
        // "doesn't break the query" test was replaced by this
        // and the two above; an unknown column used to be a
        // silent 200 with unfiltered data, now it's a clear
        // 400.
        FilterCriteria filter = new FilterCriteria();
        filter.setColumn("notAColumn");
        filter.setValue("x");
        filter.setOperator(Operator.EQUALS);

        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setFilterCriteria(new ArrayList<>(List.of(filter)));

        mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("pagination_validation"));
    }

    @Test
    void page_withSearchText_filtersAcrossStringColumns() throws Exception {
        // Session C: the type-ahead searchText field. The
        // framework's JpaPaginationMapper.toSpecification
        // overload composes the searchText OR-clause across
        // the projection's String columns (species / color /
        // joined beach.name in the example) and AND-composes
        // the result with the per-criterion predicates (none
        // here, so just the OR). The seeded dataset has 50
        // Tan shells (even indices); a "tan" search must
        // match those 50 via the color column. None of the
        // species names ("Species-000".."Species-099") nor
        // the beach name ("Test Beach") contain "tan", so
        // this case exercises exactly one of the three
        // OR-arms.
        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setSortBy(List.of(new SortBy("species", true)));
        request.setSearchText("tan");

        MvcResult result = mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCount").value(50))
            .andExpect(jsonPath("$.items.length()").value(5))
            .andReturn();

        PaginationResponse<ShellRow> body = objectMapper.readValue(
            result.getResponse().getContentAsString(),
            objectMapper.getTypeFactory().constructParametricType(
                PaginationResponse.class, ShellRow.class));
        for (ShellRow row : body.getItems()) {
            assertTrue("Tan".equals(row.getColor()),
                "every item must have color 'Tan' (searchText 'tan' matches via the color OR-arm)");
        }
    }

    @Test
    void page_withSearchTextAndColumnFilter_areAndComposed() throws Exception {
        // Session C: searchText and filterCriteria coexist on
        // the request and are AND-composed server-side.
        // searchText 'test' matches the beach name 'Test
        // Beach' (the joined beach.name OR-arm) — that's
        // all 100 shells. The column filter
        // (color EQUALS 'Tan') further restricts to the 50
        // Tan shells. The expected totalCount is 50 (the
        // intersection), not 100 (search alone) or some
        // union-style value.
        FilterCriteria filter = new FilterCriteria();
        filter.setColumn("color");
        filter.setValue("Tan");
        filter.setOperator(Operator.EQUALS);

        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setSortBy(List.of(new SortBy("species", true)));
        request.setFilterCriteria(new ArrayList<>(List.of(filter)));
        request.setSearchText("test");

        MvcResult result = mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCount").value(50))
            .andExpect(jsonPath("$.items.length()").value(5))
            .andReturn();

        PaginationResponse<ShellRow> body = objectMapper.readValue(
            result.getResponse().getContentAsString(),
            objectMapper.getTypeFactory().constructParametricType(
                PaginationResponse.class, ShellRow.class));
        for (ShellRow row : body.getItems()) {
            assertTrue("Tan".equals(row.getColor()),
                "every item must have color 'Tan' (searchText matches via beach; "
                + "column filter restricts to color='Tan')");
        }
    }

    @Test
    void page_withSearchTextInFilterCriteria_returns400() throws Exception {
        // Session C contract: searchText is a request-level
        // field, not a FilterCriteria entry. The
        // framework's JpaPaginationMapper overload never
        // calls resolver.toPredicate("searchText", ...); it
        // routes request-level searchText to
        // toSearchTextPredicate(...) instead. The resolver
        // includes "searchText" in its supports() set so the
        // unknown-column guard still catches typos like
        // "saerchText", but the toPredicate("searchText", ...)
        // path throws a clear "use the searchText request
        // field" error. This case pins that contract: a
        // FilterCriteria with column=="searchText" returns
        // HTTP 400.
        FilterCriteria filter = new FilterCriteria();
        filter.setColumn("searchText");
        filter.setValue("tan");
        filter.setOperator(Operator.EQUALS);

        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setFilterCriteria(new ArrayList<>(List.of(filter)));

        mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("pagination_validation"));
    }
}
