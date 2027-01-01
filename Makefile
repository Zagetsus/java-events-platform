.DEFAULT_GOAL := help

.PHONY: help run format lint test e2e coverage check verify up down ps db

help:
	@echo "THE WOLF - Java Events Platform"
	@echo ""
	@echo "make run      Start application"
	@echo "make format   Format source code"
	@echo "make lint     Run code quality checks"
	@echo "make test     Run tests"
	@echo "make e2e      Run distributed workflow tests"
	@echo "make coverage Generate HTML and XML coverage reports"
	@echo "make check    Run full verification"
	@echo "make verify   Format and verify"
	@echo "make up       Start infrastructure"
	@echo "make down     Stop infrastructure"
	@echo "make ps       List containers"
	@echo "make db       Open PostgreSQL console"
	@echo "make idp-setup / idp-up / idp-down / idp-ps   Optional local Keycloak"
	@echo "make monitoring-up / monitoring-down / monitoring-ps   Optional local dashboards"
	@echo "make perf-install / perf-health   Install native k6 or check host and runner connectivity"
	@echo "make perf-check / perf-auth   Validate k6 plans or enter local access tokens"
	@echo "make perf-smoke / perf-read / perf-register / perf-capacity / perf-cache-on / perf-cache-off"

run:
	./gradlew bootRun

format:
	./gradlew format

lint:
	./gradlew lint

test:
	./gradlew test

e2e:
	./gradlew test --tests '*DistributedWorkflowE2ETest'

coverage:
	./gradlew jacocoTestReport

check:
	./gradlew check

verify:
	./gradlew format
	./gradlew check

up:
	docker compose up -d

down:
	docker compose down

ps:
	docker compose ps

db:
	docker compose exec postgres psql -U events -d events

.PHONY: idp-setup idp-up idp-down idp-ps
IDP_COMPOSE = docker compose -f compose.keycloak.yaml

idp-setup:
	sh config/keycloak/setup.sh

idp-up: idp-setup
	$(IDP_COMPOSE) up -d

idp-down:
	$(IDP_COMPOSE) down

idp-ps:
	$(IDP_COMPOSE) ps

.PHONY: monitoring-up monitoring-down monitoring-ps
MONITORING_COMPOSE = MONITORING_UID=$(shell id -u) MONITORING_GID=$(shell id -g) docker compose -f compose.monitoring.yaml

monitoring-up:
	@mkdir -p .monitoring && chmod 700 .monitoring
	@mkdir -p .monitoring/logs .monitoring/offsets && chmod 700 .monitoring/logs .monitoring/offsets
	@test -s .monitoring/grafana_password || (openssl rand -hex 24 > .monitoring/grafana_password && chmod 644 .monitoring/grafana_password)
	$(MONITORING_COMPOSE) up -d --build --wait

monitoring-down:
	$(MONITORING_COMPOSE) down

monitoring-ps:
	$(MONITORING_COMPOSE) ps

PERF_TARGETS = perf-smoke perf-read perf-register perf-capacity perf-cache-on perf-cache-off
.PHONY: perf-check perf-install perf-health perf-auth $(PERF_TARGETS)

perf-check:
	python3 -B -m unittest discover -s performance
	python3 -B performance/run.py check

perf-install perf-health perf-auth $(PERF_TARGETS):
	python3 -B performance/run.py $(@:perf-%=%)
