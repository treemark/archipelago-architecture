# examples/pacific-atoll/dev-proxy/Dockerfile
# Builds the dev-proxy container image. Recorded in
# dev-log/docker-build-plugin/docker-image-plugin-plan.md +
# dev-log/docker-build-plugin/docker-image-plugin-dev-proxy-wiring.md.
# Build-only — the run path lives in docker-compose.yaml +
# the dev-proxy build.gradle's runDevProxy task.
FROM nginx:1.27.5-alpine
# The nginx.conf is committed next to this Dockerfile. Plain
# COPY is enough; nginx:alpine expands to /etc/nginx/.
COPY nginx.conf /etc/nginx/nginx.conf
# Container-side /etc/nginx/paths.local. Baked into the image so
# docker-compose does NOT bind-mount the host's mkcert-generated
# paths.local (whose host-absolute paths would be invalid inside
# the container). The bind-mount targets (/etc/nginx/cert.pem +
# /etc/nginx/cert-key.pem) line up with the docker-compose.yaml
# volume mounts.
COPY paths-docker.local /etc/nginx/paths.local
