package com.archipelago.pagination.example;

import com.archipelago.core.jpa.mockdata.MockDataService;
import com.archipelago.pagination.example.domain.Beach;
import com.archipelago.pagination.example.domain.SeaShell;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Seeds the example with 10 beaches × 10 shells = 100 shells on a
 * fresh database, fired once on {@link ApplicationReadyEvent} if
 * the {@code beach} table is empty.
 *
 * <p>Lives in a separate {@code @Component} (rather than as a method
 * on {@link PaginationExampleApplication}) so {@code @Profile("!test")}
 * works as expected: Spring's profile-aware condition evaluator only
 * acts on {@code @Bean} methods and on {@code @Component} classes,
 * not on arbitrary methods of a {@code @SpringBootApplication} class.
 * Under the {@code test} profile (active in
 * {@code ShellPaginationControllerIT}), the bean is not registered
 * and {@code initData} does not fire — so tests that need
 * deterministic data are not racing with the production seed path
 * and are not seeing 100 + 1 = 101 shells in their
 * {@code beachRepository.findAll()} assertions.
 */
@Slf4j
@Component
@Profile("!test")
public class MockDataSeeder {

    @Autowired
    MockDataService mockDataService;

    @PersistenceContext
    EntityManager em;

    @Autowired
    TransactionTemplate txTemplate;

    @EventListener(ApplicationReadyEvent.class)
    public void initData() {
        if (em.createQuery("select b from Beach b").getResultList().isEmpty()) {
            log.info("No data found, initializing mock data");
            txTemplate.execute(tx -> {
                mockDataService.mock(() -> {
                    for (int i = 0; i < 10; i++) {
                        Beach beach = mockDataService.create(Beach.class);
                        em.persist(beach);
                        mockDataService.registerSingleton(beach);
                        for (int j = 0; j < 10; j++) {
                            SeaShell shell = mockDataService.create(SeaShell.class);
                            em.persist(shell);
                        }
                    }
                    return null;
                });
                return null;
            });
        }
    }
}