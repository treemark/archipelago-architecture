package com.archipelago.pagination.example;

import com.archipelago.core.jpa.mockdata.MockDataService;
import com.archipelago.pagination.example.domain.Beach;
import com.archipelago.pagination.example.domain.SeaShell;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.LifecycleEvent;
import org.apache.catalina.LifecycleListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Standalone paginated-table example. Demonstrates the framework's
 * {@code core:spring:pagination} contract end-to-end against a real
 * Postgres database (production-shaped, not H2).
 *
 * <p>Per the team's "same DB in tests and examples as we would in
 * production" direction, the example is configured for PostgreSQL —
 * see {@code application.yml} for the production profile and
 * {@code application-test.yml} for the Testcontainers-based test profile.
 */
@Slf4j
@SpringBootApplication(scanBasePackages = {"com.archipelago.core", "com.archipelago.pagination.example"})
public class PaginationExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaginationExampleApplication.class, args);
    }

    @Autowired
    MockDataService mockDataService;

    @PersistenceContext()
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
