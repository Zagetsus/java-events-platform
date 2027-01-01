# The upstream scratch image has no HTTP client for the Compose readiness probe.
FROM otel/opentelemetry-collector-contrib:0.167.0 AS collector
FROM busybox:1.37.0-musl
COPY --from=collector /otelcol-contrib /otelcol-contrib
USER 10001:10001
ENTRYPOINT ["/otelcol-contrib"]
