# ADR: Integration tests run as `*IT` under failsafe, in `mvn verify`

> Date: 2026-12-04
> Status: ✅ Active

## Context

The Finary import (`FinaryImportService`) gained three integration test classes:

- `controller/FinaryImportControllerIT`: the HTTP layer (`@WebMvcTest` + MockMvc), covering multipart binding, status codes and the JSON contract that the pure-Mockito controller tests cannot see.
- `service/FinaryImportServiceIT`: service + JPA against **real PostgreSQL 16** (Testcontainers + the full Flyway chain).
- `service/FinaryImportRollbackIT`: the same stack without the `@DataJpaTest` outer transaction, with a `@MockitoBean` that fails mid-import, to prove that `@Transactional` rolls back a partial import.

They were named `*IT`, but surefire only picks up `*Test`, `*Tests` and `*TestCase`, and Spring Boot declares `maven-failsafe-plugin` only in `pluginManagement`. So `mvn test`, `mvn verify` and CI (`mvn -B test`) all skipped them. They only ran when someone named them with `-Dtest=...`.

Two of these choices also depart from [`testing.md`](../conventions/testing.md): MockMvc, which the convention says is not used anywhere, and Testcontainers outside data-mutating migrations.

## Decision

- Keep the `*IT` suffix and bind `maven-failsafe-plugin` (`integration-test` + `verify`) in `backend/pom.xml`, with the same `api.version=1.44` pin as surefire, because failsafe does not read surefire's configuration.
- `mvn test` runs the unit tests only. `mvn verify` runs the unit tests, then the integration tests.
- Keep the files in the flat, package-mirrored layout (`src/test/java/com/picsou/<package>/`). There is no `integration/` directory.
- Allow MockMvc and Testcontainers **in `*IT` classes only**, for an integration whose defect H2 or pure Mockito would hide.

## Alternatives considered

### Rename to `*IntegrationTest` (surefire picks them up)

- **Pros**: no `pom.xml` change, and they run in today's `mvn test` and CI.
- **Cons**: unit and integration tests share one phase, so every `mvn test` pays for the Docker containers and the Spring context, and a fast "unit only" run is gone.

### Separate source set (`src/integration-test/java`)

- **Pros**: physical separation.
- **Cons**: needs `build-helper-maven-plugin`, IDE setup and duplicated resources, and it breaks the existing "no unit/integration directory split" convention for no gain over a suffix.

### H2 instead of PostgreSQL for `FinaryImportServiceIT`

- **Pros**: no Docker, faster.
- **Cons**: H2 cannot run the Flyway chain (PostgreSQL enums, `split_part()`, partial indexes), so the schema under test would not be the production schema. That defeats an integration test of persistence.

## Reasoning

This is the standard Maven split: `test` is for unit tests and `verify` for checks that come after them. Failsafe also runs `post-integration-test` before failing the build, which suits tests that start containers. The suffix alone decides the phase, so no folder or test-code change was needed.

## Trade-offs accepted

- CI still runs `mvn -B test`, so it does **not** run the `*IT` classes until `.github/workflows/ci.yml` switches to `mvn -B verify`. That file is shared and the switch is left to the team.
- `mvn verify` needs Docker for the two Testcontainers classes. Without Docker they skip through `@EnabledIf("dockerAvailable")`, like the migration tests.

## Consequences

- `backend/pom.xml`: a new `maven-failsafe-plugin` block.
- `docs/conventions/testing.md`: documents the `*IT` / `verify` split and the two scoped exceptions (MockMvc, Testcontainers).
- Verified on 2026-12-04: `mvn verify` ran 193 unit tests (surefire), then 21 integration tests (failsafe: 8 + 11 + 2), with BUILD SUCCESS.
