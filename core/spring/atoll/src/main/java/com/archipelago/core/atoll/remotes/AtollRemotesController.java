package com.archipelago.core.atoll.remotes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The framework's atoll-shape BFF endpoint: {@code GET /api/atoll/remotes}
 * returns the list of islands the atoll is configured to host.
 *
 * <p>The SPA's chrome fetches the list once at app boot (or when
 * the user opens the menu for the first time; the slim-frontend
 * rule keeps the data-fetch concern in the menu component) and
 * renders the atoll menu by walking the list. Each entry carries
 * the {@code label} + {@code pathPrefix} for the menu link and the
 * {@code scope} + {@code url} + {@code exposedModule} for the
 * federation host's {@code loadRemote} call.
 *
 * <p>The endpoint is auto-configured by
 * {@link AtollRemotesAutoConfiguration}; a consumer can swap the
 * controller for a different URL surface (e.g. prefix-mounted at
 * {@code /shell/remotes}) by registering a subclass bean.
 *
 * <h2>Why {@code /api/atoll/remotes} (not {@code /api/shell/remotes})</h2>
 * The v3 master plan originally specified {@code /api/shell/remotes}
 * (Session C of the prior chain). The current session renames it to
 * {@code /api/atoll/remotes} because:
 *
 * <ol>
 *   <li>The endpoint lives in {@code core/spring/atoll/} (the
 *       atoll-shape lib), not in the shell island's
 *       {@code atoll-shell-mvp} plan.</li>
 *   <li>Other atoll-shape endpoints (the per-endpoint URLs the
 *       slim-frontend prop types reference —
 *       {@code /api/atoll/me}, {@code /api/atoll/configuration/alerts})
 *       use the same {@code /api/atoll/*} prefix; consistency
 *       helps the SPA's generated client and the URL surface as
 *       a whole.</li>
 * </ol>
 *
 * <p>The deviation is acknowledged in this session; a follow-up
 * open question in {@code dev-log/atoll/atoll-open-questions.md}
 * will track whether to keep {@code /api/atoll/*} or revert to
 * {@code /api/shell/*} once Session 7 (the BFF concretion) lands.
 */
@RestController
@RequestMapping("/api/atoll")
public class AtollRemotesController {

    private static final Logger log = LoggerFactory.getLogger(AtollRemotesController.class);

    private final List<IslandDescriptor> islands;

    public AtollRemotesController(AtollRemotesProperties properties) {
        this.islands = List.copyOf(properties.islands());
        log.info("AtollRemotesController: bound {} island(s) from atoll.islands: {}",
            islands.size(), islands);
    }

    /**
     * The hosted-islands manifest. Returns the bound list verbatim;
     * no filtering, no enrichment. The SPA's chrome is the source of
     * truth for "which island is shown to which user" — the BFF
     * returns the configuration; the SPA renders the user view.
     */
    @GetMapping("/remotes")
    public List<IslandDescriptor> islands() {
        return islands;
    }
}