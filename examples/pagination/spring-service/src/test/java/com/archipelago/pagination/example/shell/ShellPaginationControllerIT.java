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
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test for {@link ShellPaginationController#postPage}. Boots
 * the example against a Testcontainers-managed Postgres, seeds a
 * deterministic 100-shell dataset (1 beach × 100 shells), and asserts
 * the end-to-end wire shape of {@code POST /api/seashell/page}.
 *
 * <p>Three assertions:
 * <ol>
 *   <li>Sorted + paged request returns the expected slice and
 *       {@code totalCount}.</li>
 *   <li>{@code FilterCriteria} on the request does not break the
 *       query (empty-wiring path is currently a no-op).</li>
 *   <li>Invalid {@code pageSize} returns HTTP 400 (via
 *       {@code PaginationExceptionHandler}).</li>
 * </ol>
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
    void page_withFilterCriteria_doesNotBreakQuery() throws Exception {
        // The repository's findPage JPQL does not currently consume
        // filterCriteria (the dynamic filter wiring is a follow-up
        // session; see pagination-end-to-end-plan.md "Out of scope").
        // This test asserts only that supplying a filter does NOT 500
        // the request — the empty-wiring path must still produce a
        // valid 5-item page with totalCount == 100.
        FilterCriteria filter = new FilterCriteria();
        filter.setColumn("color");
        filter.setValue("Tan");
        filter.setOperator(Operator.EQUALS);

        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(5);
        request.setSortBy(List.of(new SortBy("species", true)));
        request.setFilterCriteria(new ArrayList<>(List.of(filter)));

        mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCount").value(SHELL_COUNT))
            .andExpect(jsonPath("$.start").value(0))
            .andExpect(jsonPath("$.items.length()").value(5));
    }

    @Test
    void page_withInvalidPageSize_returns400() throws Exception {
        // PaginationMapper.toPageable rejects pageSize <= 0 with
        // PaginationValidationException; PaginationExceptionHandler
        // maps that to HTTP 400.
        PaginationRequest request = new PaginationRequest();
        request.setStart(0);
        request.setPageSize(0);

        mockMvc.perform(post("/api/seashell/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("pagination_validation"));
    }
}
