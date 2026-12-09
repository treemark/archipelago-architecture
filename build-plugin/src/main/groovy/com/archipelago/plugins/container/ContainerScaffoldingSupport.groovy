package com.archipelago.plugins.container

import org.gradle.api.Project

/**
 * Shared scaffolding for Archipelago container modules.
 *
 * Produces the per-runtime stock files a container needs so that
 * {@code archipelago.publish-container-ecr} can ship an image without
 * knowing whether it is a Spring Boot jar, a Vite bundle, or a future
 * Python/Node payload:
 * <ul>
 *   <li>{@code spring-service} — a single-stage {@code eclipse-temurin:21-jre}
 *       Dockerfile that COPYs {@code app.jar} (staged from the bootJar).</li>
 *   <li>{@code react-container} — a single-stage {@code nginx:1.27-alpine}
 *       Dockerfile plus a SPA-fallback {@code nginx.conf} that COPYs
 *       {@code dist/} (staged from the consumer's static dir).</li>
 * </ul>
 *
 * Two code paths, mirroring {@code ReactScaffoldingSupport}:
 * <ol>
 *   <li>Config-time auto-provision — the tier plugin calls
 *       {@link #provisionDockerfile} when {@code archipelago.docker-image} is
 *       applied, so {@code dockerBuildImage} works on a fresh checkout.</li>
 *   <li>The {@code scaffoldContainerDockerfile} task — one-shot regeneration
 *       with {@code -Poverwrite=true}.</li>
 * </ol>
 *
 * Idempotency: none of the public methods overwrite an existing file unless
 * {@code overwrite} is true. Escape hatch:
 * {@code -Parchipelago.<tier>.scaffoldDockerfile=false} disables auto-provision
 * for a single run.
 *
 * No port parameter. The Java image declares no port (the app binds
 * {@code application.yml}'s {@code server.port}, overridable by
 * {@code SERVER_PORT}); the nginx image listens on 80, its own fixed
 * convention. See the container-port-ownership decision (D45).
 */
class ContainerScaffoldingSupport {

    static final String SCAFFOLD_TASK = 'scaffoldContainerDockerfile'
    static final String STAGE_TASK = 'stageContainerContext'

    /** Name of the staged build dir ({@code build/docker}). */
    static final String CONTEXT_DIR_NAME = 'docker'

    /** {@code <buildDir>/docker} — the image build context the tiers stage into. */
    static File contextDir(Project project) {
        new File(project.buildDir, CONTEXT_DIR_NAME)
    }

    static String escapeHatchProperty(String tier) {
        "archipelago.${tier}.scaffoldDockerfile"
    }

    static boolean scaffoldDisabled(Project project, String tier) {
        project.findProperty(escapeHatchProperty(tier))?.toString()?.trim()?.toLowerCase() == 'false'
    }

    static boolean overwrite(Project project) {
        project.findProperty('overwrite')?.toString()?.trim()?.toLowerCase() == 'true'
    }

    /**
     * Config-time auto-provision. No-op when the Dockerfile already exists
     * (and {@code nginx.conf}, for react). Returns the created files.
     */
    static List<File> provisionDockerfile(Project project, String tier) {
        if (scaffoldDisabled(project, tier)) { return [] }
        return writeDockerfile(project, tier, false)
    }

    /**
     * Task-path regeneration. With {@code -Poverwrite=true} the stock files are
     * rewritten even if they exist; otherwise delegates to the idempotent
     * provisioner. Returns the files written.
     */
    static List<File> scaffoldDockerfile(Project project, String tier) {
        if (scaffoldDisabled(project, tier)) { return [] }
        return writeDockerfile(project, tier, overwrite(project))
    }

    /**
     * Registers {@code scaffoldContainerDockerfile} on {@code project}, calling
     * back into {@link #scaffoldDockerfile}. Shared by the spring and react tiers
     * so the task name and behaviour stay uniform.
     */
    static void registerScaffoldTask(Project project, String tier) {
        project.tasks.register(SCAFFOLD_TASK) {
            group = 'docker'
            description = "Scaffolds a stock Dockerfile (${tier}) if none exists; -Poverwrite=true regenerates."
            doLast {
                def written = scaffoldDockerfile(project, tier)
                if (written.isEmpty()) {
                    project.logger.lifecycle("${SCAFFOLD_TASK}: files already present; nothing to write.")
                } else {
                    written.each { project.logger.lifecycle("${SCAFFOLD_TASK}: wrote ${it.name}") }
                }
            }
        }
    }

    private static List<File> writeDockerfile(Project project, String tier, boolean overwrite) {
        def created = []
        def dockerfile = new File(project.projectDir, 'Dockerfile')
        if (overwrite || !dockerfile.exists()) {
            dockerfile.text = buildDockerfile(tier)
            created << dockerfile
        } else {
            warnIfStale(project, dockerfile, tier)
        }
        if (tier == 'react-container') {
            def nginxConf = new File(project.projectDir, 'nginx.conf')
            if (overwrite || !nginxConf.exists()) {
                nginxConf.text = buildNginxConf()
                created << nginxConf
            }
        }
        return created
    }

    /** Nudges a consumer whose Dockerfile still COPYs the pre-staging path. */
    private static void warnIfStale(Project project, File dockerfile, String tier) {
        def text = dockerfile.text
        def stale = tier == 'spring-service'
            ? (text.contains('build/libs') || text.contains('*.jar'))
            : text.contains('COPY build/')
        if (stale) {
            project.logger.warn(
                "${dockerfile.name} still references a pre-staging build path. " +
                "Regenerate with ./gradlew ${SCAFFOLD_TASK} -Poverwrite=true.")
        }
    }

    static String buildDockerfile(String tier) {
        if (tier == 'spring-service') { return SPRING_DOCKERFILE }
        if (tier == 'react-container') { return REACT_DOCKERFILE }
        throw new IllegalArgumentException("Unknown container tier: ${tier}")
    }

    static String buildNginxConf() { NGINX_CONF }

    private static final String SPRING_DOCKERFILE = '''\
# Generated by archipelago.spring-service (scaffoldContainerDockerfile).
# This image declares no port: the app binds `server.port` from
# application.yml (or the `SERVER_PORT` env var). Run with
# `docker run -p <port>:<port> <image>`.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY app.jar app.jar
ENTRYPOINT ["java","-jar","/app/app.jar"]
'''

    private static final String REACT_DOCKERFILE = '''\
# Generated by archipelago.react-container (scaffoldContainerDockerfile).
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY dist/ /usr/share/nginx/html/
EXPOSE 80
'''

    private static final String NGINX_CONF = '''\
# SPA fallback routing: unknown paths serve index.html so client-side
# routing works; index.html is never cached so new deploys are picked
# up immediately. Static assets are cache-immutable.
server {
    listen 80;
    server_name _;

    root /usr/share/nginx/html;
    index index.html;

    location / {
        try_files $uri $uri/ /index.html;
    }

    location = /index.html {
        add_header Cache-Control "no-cache";
    }

    location ~* \\.(js|css|png|jpg|jpeg|gif|svg|ico|woff2?)$ {
        expires 1y;
        add_header Cache-Control "public, immutable";
        try_files $uri =404;
    }
}
'''
}
