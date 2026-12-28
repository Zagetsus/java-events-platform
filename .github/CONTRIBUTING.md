<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Contributing

## Development Environment

Required tools:

- Java 25
- Docker
- Git

Use the Gradle Wrapper provided by the project.

## Git Hooks

After cloning the repository, enable the version-controlled Git hooks:

```bash
git config --local core.hooksPath .githooks
```

The hooks enforce Conventional Commits and execute quality checks
before commits and pushes.

## Code Quality

```bash
./gradlew format
./gradlew lint
./gradlew test
./gradlew check
```

All changes should pass the verification lifecycle before submission.

## Commit Messages

Follow the Conventional Commits specification.

Examples:

```text
feat(registration): introduce registration cancellation
fix(event): correct event validation
docs(ADR): document architectural decision
test(waitlist): verify participant promotion
```

## Architecture

Respect the modular monolith and hexagonal architecture boundaries.

Keep domain and application logic independent of infrastructure
frameworks. Document significant architectural decisions through ADRs.

- [Architecture Overview](../docs/architecture/overview.md)
- [Architecture Decision Records](../docs/architecture/ADR)
- [Business Rules](../docs/domain/business-rules.md)
- [Roadmap](../docs/roadmap.md)

## Branching Strategy

The project follows a lightweight GitHub Flow.

Create a dedicated branch from `main` for each coherent change:

- `feat/` — New features
- `fix/` — Bug fixes
- `refactor/` — Code restructuring
- `chore/` — Maintenance and infrastructure
- `docs/` — Documentation
- `test/` — Testing improvements

Changes are integrated into `main` through pull requests after
the required verification checks have passed.

## Pull Requests

Keep pull requests focused on a coherent change. Include relevant
tests and update API contracts or architectural documentation when
necessary.


---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>