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
