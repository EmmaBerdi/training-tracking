# The collector image has nothing but its binary, so a compose healthcheck has no way to call the
# health_check extension. busybox is a multi-call binary that picks its applet from its own file
# name: copied in as `wget`, it is a static wget and nothing else, so no shell comes along.
FROM busybox:1.36.1-musl@sha256:3c6ae8008e2c2eedd141725c30b20d9c36b026eb796688f88205845ef17aa213 AS busybox

FROM otel/opentelemetry-collector-contrib:0.166.0@sha256:3e18fe04181de50bdd72e23ad4a4d6214b54351e63d496f1c58127cc4541ad7f AS base
COPY --from=busybox /bin/busybox /usr/local/bin/wget

# One target per compose service. Configs are baked in rather than mounted: compose recreates a
# container when its image changes, not when a mounted file does, so a config change has to change
# the image to reach the Pi on deploy.
FROM base AS collector
COPY otel-collector.yaml /etc/otelcol-contrib/config.yaml

FROM base AS log-agent
COPY log-agent.yaml /etc/otelcol-contrib/config.yaml
