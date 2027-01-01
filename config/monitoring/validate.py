"""Check the local stack and every provisioned PromQL query without starting containers."""

import json
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

import yaml


ROOT = Path(__file__).resolve().parents[2]
MONITORING = ROOT / "config/monitoring"
GRAFANA = MONITORING / "grafana"


def read_yaml(path):
    return yaml.safe_load(path.read_text())


def require(condition, description):
    if not condition:
        raise ValueError(description)


def validate_services():
    config = subprocess.check_output(
        ["docker", "compose", "-f", ROOT / "compose.monitoring.yaml", "config", "--format", "json"]
    )
    services = json.loads(config)["services"]
    require(set(services) == {"prometheus", "grafana", "collector", "loki", "tempo"}, "Unexpected monitoring services")
    published = {"collector": "4319", "prometheus": "9090", "grafana": "3000"}
    for name, service in services.items():
        require(service["healthcheck"]["test"], f"Missing health check for {name}")
        ports = service.get("ports", [])
        require([str(port["published"]) for port in ports] == ([published[name]] if name in published else []),
                f"Unexpected ports on {name}")
        for port in ports:
            require(port["host_ip"] == "127.0.0.1", f"Public port on {name}")
    collector = read_yaml(MONITORING / "collector/metrics.yaml")
    pipelines = collector["service"]["pipelines"]
    require(pipelines["metrics"] == {"receivers": ["otlp"], "exporters": ["prometheus"]}, "Metrics path changed")
    require(pipelines["traces"] == {"receivers": ["otlp"], "exporters": ["otlp_http/tempo"]}, "Trace path changed")
    require(pipelines["logs"] == {"receivers": ["filelog/events"], "processors": ["transform/events"],
                                  "exporters": ["otlp_http/loki"]}, "Unexpected log path")
    require(collector["receivers"]["otlp"]["protocols"]["http"]["endpoint"] == "0.0.0.0:4318"
            and services["collector"]["ports"][0]["target"] == 4318, "Invalid OTLP receiver")
    require(collector["exporters"]["otlp_http/tempo"]["endpoint"] == "http://tempo:4318", "Invalid Tempo endpoint")
    require(collector["exporters"]["otlp_http/loki"]["endpoint"] == "http://loki:3100/otlp", "Invalid Loki endpoint")
    validate_storage(services, collector)
    exporter = collector["exporters"]["prometheus"]
    require(exporter["translation_strategy"] == "UnderscoreEscapingWithoutSuffixes", "Unexpected metric names")
    scrape = read_yaml(MONITORING / "prometheus/prometheus.yml")["scrape_configs"]
    port = exporter["endpoint"].split(":")[-1]
    require(scrape[0]["static_configs"][0]["targets"] == [f"collector:{port}"], "Invalid scrape target")
    return services["grafana"]


def validate_storage(services, collector):
    for name in ("loki", "tempo"):
        require(any(v["type"] == "volume" and v["target"] == "/data" for v in services[name]["volumes"]),
                f"Missing persistent data volume for {name}")
    loki = read_yaml(MONITORING / "storage/loki.yaml")
    tempo = read_yaml(MONITORING / "storage/tempo.yaml")
    require(loki["compactor"]["retention_enabled"] and loki["limits_config"]["retention_period"] == "72h",
            "Loki retention must be enabled")
    require(tempo["overrides"]["defaults"]["compaction"]["block_retention"] == "72h", "Unexpected trace retention")
    require(loki["limits_config"]["otlp_config"] == {"resource_attributes": {
        "ignore_defaults": True, "attributes_config": [{"action": "index_label", "attributes": ["service.name"]}]
    }}, "Only the service name may be indexed")
    mounts = {v["target"]: v for v in services["collector"]["volumes"]}
    require(mounts["/app-logs"]["read_only"] and
            Path(mounts["/app-logs"]["source"]) == ROOT / ".monitoring/logs", "Unsafe log mount")
    reader = collector["receivers"]["filelog/events"]
    require(reader["include"] == ["/app-logs/events.json", "/app-logs/events.*.*.json"], "Unexpected log files")
    require(reader["storage"] == "file_storage" and "file_storage" in collector["service"]["extensions"]
            and collector["extensions"]["file_storage"]["directory"] == "/offsets"
            and not mounts["/offsets"].get("read_only"), "Missing writable checkpoints")
    statements = collector["processors"]["transform/events"]["log_statements"]
    require(all(field in statements[0] for field in ('"traceId"', '"spanId"')), "Missing log correlation")
    logging = ET.parse(ROOT / "src/main/resources/local-logs.xml")
    require(logging.find('logger[@name="io.github.zagetsus.events"]/appender-ref[@ref="FILE"]') is not None
            and logging.find('root/appender-ref[@ref="CONSOLE"]') is not None
            and logging.find('root/appender-ref[@ref="FILE"]') is None, "Unexpected logging scope")


def validate_correlation(provisioning):
    sources = read_yaml(provisioning / "datasources/correlation.yaml")["datasources"]
    by_type = {source["type"]: source for source in sources}
    for name, port in (("tempo", 3200), ("loki", 3100)):
        source = by_type[name]
        require(source["url"] == f"http://{name}:{port}" and source["uid"] == f"wolf-{name}"
                and source["access"] == "proxy", f"Invalid {name} provisioning")
    link = by_type["loki"]["jsonData"]["derivedFields"][0]
    sample = "abcdef01" * 4
    match = re.search(link["matcherRegex"], json.dumps({"traceId": sample}))
    require(match and match.group(1) == sample and link["datasourceUid"] == "wolf-tempo"
            and link["url"] == "$${__value.raw}", "Invalid log-to-trace link")
    reverse = by_type["tempo"]["jsonData"]["tracesToLogsV2"]
    require(reverse["datasourceUid"] == "wolf-loki" and reverse["customQuery"]
            and "$${__span.traceId}" in reverse["query"], "Invalid trace-to-log link")


def validate_dashboards(service):
    mounts = {v["target"]: Path(v["source"]) for v in service["volumes"]}
    provisioning = mounts["/etc/grafana/provisioning"]
    validate_correlation(provisioning)
    source = read_yaml(provisioning / "datasources/prometheus.yaml")["datasources"][0]
    require(source["type"] == "prometheus" and source["url"] == "http://prometheus:9090", "Invalid datasource")
    provider = read_yaml(provisioning / "dashboards/events.yaml")["providers"][0]
    folder = mounts[provider["options"]["path"]]
    dashboards = set()
    queries = []
    for file in folder.glob("*.json"):
        dashboard = json.loads(file.read_text())
        require(dashboard["uid"] not in dashboards, f"Duplicate UID in {file}")
        dashboards.add(dashboard["uid"])
        for panel in dashboard["panels"]:
            if panel["type"] == "row":
                continue
            require(panel["targets"], f"Missing query in {panel['title']}")
            for target in panel["targets"]:
                require(target["datasource"]["uid"] == source["uid"], f"Unresolved datasource in {file}")
                queries.append(target["expr"])
    require(dashboards == {"wolf-platform", "wolf-messaging"}, "Missing dashboards")
    return queries


def validate_queries(queries):
    directory = MONITORING / "prometheus"
    subprocess.run(["promtool", "check", "config", "prometheus.yml"], cwd=directory, check=True)
    rules = read_yaml(directory / "alerts.yml")["groups"][0]["rules"]
    for expr in queries + [rule["expr"] for rule in rules]:
        for name in ("events_outbox_pending", "events_outbox_oldest_pending_age"):
            if name in expr:
                require(f"max({name}" in expr, "Shared backlog gauges must use max across publishers")
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "dashboards.yml"
        records = [{"record": f"dashboard_query_{i}", "expr": expr} for i, expr in enumerate(queries)]
        path.write_text(yaml.safe_dump({"groups": [{"name": "dashboards", "rules": records}]}))
        subprocess.run(["promtool", "check", "rules", path], check=True)


if __name__ == "__main__":
    validate_queries(validate_dashboards(validate_services()))
