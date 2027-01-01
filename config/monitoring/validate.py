"""Check the local stack and every provisioned PromQL query without starting containers."""

import json
import subprocess
import tempfile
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
    require(set(services) == {"prometheus", "grafana", "collector"}, "Unexpected monitoring services")
    for name, service in services.items():
        require(service["healthcheck"]["test"], f"Missing health check for {name}")
        for port in service["ports"]:
            require(port["host_ip"] == "127.0.0.1", f"Public port on {name}")
    collector = read_yaml(MONITORING / "collector/metrics.yaml")
    require(set(collector["service"]["pipelines"]) == {"metrics"}, "Expected a metrics-only collector")
    exporter = collector["exporters"]["prometheus"]
    require(exporter["translation_strategy"] == "UnderscoreEscapingWithoutSuffixes", "Unexpected metric names")
    scrape = read_yaml(MONITORING / "prometheus/prometheus.yml")["scrape_configs"]
    port = exporter["endpoint"].split(":")[-1]
    require(scrape[0]["static_configs"][0]["targets"] == [f"collector:{port}"], "Invalid scrape target")
    return services["grafana"]


def validate_dashboards(service):
    mounts = {v["target"]: Path(v["source"]) for v in service["volumes"]}
    provisioning = mounts["/etc/grafana/provisioning"]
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
