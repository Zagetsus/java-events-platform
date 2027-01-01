# Both upstream images are distroless. Add an HTTP client for /ready probes.
FROM grafana/loki:3.7.11 AS loki-server
FROM grafana/tempo:3.1.2 AS tempo-server

FROM busybox:1.37.0-musl AS local
RUN mkdir -p /data && chown 10001:10001 /data
WORKDIR /data
USER 10001:10001

FROM local AS loki
COPY --from=loki-server /usr/bin/loki /loki
ENTRYPOINT ["/loki"]

FROM local AS tempo
USER 0
RUN ln -s /data /var/tempo
USER 10001:10001
COPY --from=tempo-server /tempo /tempo
ENTRYPOINT ["/tempo"]
