# layout-server migration: Java 11 → 17, Spring Boot 2.7.16 → 3.5.16

Scope: the `layout-server` module only. No other module, the root aggregator pom and `vuu-ui` are untouched
(`layout-server` remains commented out of the root `<modules>` list and is built standalone with
`./mvnw -f layout-server/pom.xml ...`).

## Baseline

| | Before | After |
| --- | --- | --- |
| Java | 11 | 17 |
| Spring Boot | 2.7.16 | 3.5.16 |
| Spring Framework | 5.3.x (managed) | 6.2.19 (managed) |
| Hibernate ORM | 5.6.x (managed) | 6.6.53.Final (managed) |
| H2 | 2.1.214 (managed) | 2.3.232 (managed) |
| Embedded Tomcat | 9.x | 10.1.55 |
| Springdoc | `springdoc-openapi-ui` 1.6.12 | `springdoc-openapi-starter-webmvc-ui` 2.8.16 |
| Jakarta APIs | `javax.*` | `jakarta.persistence-api` 3.1.0, `jakarta.validation-api` 3.0.2, `jakarta.servlet` (Tomcat 10) |

Baseline validation before any change (commit `508676f`): `./mvnw -f layout-server/pom.xml verify` →
BUILD SUCCESS, 85 tests, 0 failures, 0 errors. No pre-existing failures.

## Changes

### Build (`layout-server/pom.xml`)
- Parent → `spring-boot-starter-parent:3.5.16` (exact version, no ranges/snapshots/milestones).
- `<java.version>` → `17`.
- `springdoc-openapi-ui:1.6.12` → `springdoc-openapi-starter-webmvc-ui:${springdoc.version}` with
  `springdoc.version` = `2.8.16` (the Spring Boot 3.5-compatible line). This is the only dependency version
  override in the module besides the pre-existing `modelmapper` and `jetbrains annotations` pins, which are
  unchanged.
- No Hibernate, H2, Tomcat or Jackson overrides were added or needed; all are resolved by Spring Boot's
  dependency management.

### `javax.*` → `jakarta.*` (imports only, no behaviour change)
- `jakarta.persistence.*`: `model/Layout`, `model/Metadata`, `model/BaseMetadata`, `model/ApplicationLayout`,
  `utils/ObjectNodeConverter`.
- `jakarta.validation.*`: `dto/request/LayoutRequestDto`, `dto/request/MetadataRequestDto`,
  `model/BaseMetadata`, `controller/LayoutController`.
- `jakarta.servlet.http.HttpServletRequest`: `dto/response/ErrorResponse`, `exceptions/GlobalExceptionHandler`.

### Spring Data JPA 3 behaviour fix (functional, preserves the REST contract)
`CrudRepository.deleteById` no longer throws `EmptyResultDataAccessException` when the row is absent (Spring
Data 3.0+); it is silently a no-op. Both delete endpoints relied on that exception to produce `404`, so after
the upgrade they returned `204` for a non-existent layout. `LayoutService.deleteLayout` and
`ApplicationLayoutService.deleteApplicationLayout` now check `existsById` first and throw
`NoSuchElementException` (mapped to `404` by `GlobalExceptionHandler`), keeping the pre-migration contract.
The old `EmptyResultDataAccessException` handling is retained as a safety net for a concurrent delete.

### Hibernate 6 / H2 2.3
No mapping changes were required. The migration-sensitive mappings were verified by new tests rather than
changed: the `@Convert`ed `ObjectNode` written into a `JSON` column, the `@Lob` `screenshot` string inside the
`BaseMetadata` embeddable, and the `BINARY(16)` `UUID` identifiers all round-trip unchanged on Hibernate 6.6 /
H2 2.3.232. The `NON_KEYWORDS=GROUP,USER` H2 setting in `application.properties` /
`application-test.properties` remains required, because the `group` and `user` columns are still reserved
words.

### Springdoc 2
Only the starter artifact changed. `springdoc.swagger-ui.path=/swagger` still applies, so Swagger UI is served
at `/api/swagger` (302 → `/api/swagger-ui/index.html`) and the OpenAPI description at `/api/v3/api-docs`, as
before.

## Tests

Existing tests: 85 → all retained. None were disabled, deleted or weakened.

Assertions updated because the framework's own error text changed in Spring Framework 6 (response schema,
status codes and paths are unchanged — only the human-readable strings inside `messages` differ):

| Case | Before | After |
| --- | --- | --- |
| Missing `username` header | `Required request header 'username' for method parameter type String is not present` | `Required header 'username' is not present.` |
| Invalid UUID path variable | `Failed to convert value of type ...; nested exception is java.lang.IllegalArgumentException: Invalid UUID string: invalidUUID` | `Method parameter 'id': Failed to convert value of type ...; Invalid UUID string: invalidUUID` |
| Unparseable request body | `JSON parse error: ...; nested exception is com.fasterxml.jackson...` + ` at [Source: ...]` suffix | `JSON parse error: ...` (no `nested exception` clause, no source location) |

Unit tests for the two delete paths were updated to the `existsById` contract, and split so that both "row
absent" and "repository reports a missing row" are covered.

New regression tests (7 tests, migration-specific gaps in the previous coverage):
- `repository/PersistenceRegressionTest` — JSON `ObjectNode` round-trip for `Layout` and `ApplicationLayout`,
  100 kB `@Lob` screenshot round-trip, `UUID` id round-trip, and an explicit assertion that
  `deleteById` on a missing row is silent (locks in the reason for the service-level `existsById` check).
  Uses `@AutoConfigureTestDatabase(replace = NONE)` so the configured H2 URL (with `NON_KEYWORDS`) is used.
- `OpenApiDocumentationTest` — `/v3/api-docs` documents all four REST paths, and the configured `/swagger`
  path redirects to Swagger UI.

Final: `./mvnw -f layout-server/pom.xml verify` → BUILD SUCCESS, **92 tests, 0 failures, 0 errors**.

## Commands executed

```
./mvnw -f layout-server/pom.xml -version
./mvnw -f layout-server/pom.xml verify              # baseline, before changes: 85 tests pass
./mvnw -f layout-server/pom.xml -DskipTests clean compile
./mvnw -f layout-server/pom.xml test
./mvnw -f layout-server/pom.xml clean verify        # 92 tests pass, jar repackaged
./mvnw -f layout-server/pom.xml dependency:tree     # confirms Boot 3.5.16 / Hibernate 6.6 / H2 2.3.232 / Tomcat 10.1
java -jar layout-server/target/layout-server-0.0.1-SNAPSHOT.jar   # manual REST + Swagger smoke test
```

Manual smoke test against the packaged jar (context path `/api`, in-memory H2): `PUT`/`GET`/`DELETE`
`/application-layouts` (201/200/204, 404 on second delete), `POST`/`GET`/`PUT`/`DELETE` `/layouts` and
`/layouts/metadata` (201/200/204/204, 404 after delete), invalid UUID → 400, validation failure → 400 with the
same `ErrorResponse` shape, `/api/v3/api-docs` → 200, `/api/swagger` → 302 → `/api/swagger-ui/index.html` → 200.

The repository has no formatter, static-analysis or SCA job wired to `layout-server`; the repo-wide CVE and
semgrep workflows run on the pull request.

## Risks and known limitations
- Error-message strings inside the `messages` array of `ErrorResponse` changed for the three framework-generated
  cases listed above. Status codes, `ErrorResponse` fields and all URL paths are unchanged. Any client that
  matches on those exact strings would need updating; a custom handler could restore the legacy text if that is
  required.
- Spring MVC 6 no longer matches trailing slashes by default. All mappings are declared without trailing
  slashes (`/layouts`, `/layouts/{id}`, `/layouts/metadata`, `/application-layouts`), so documented URLs behave
  as before, but a client calling e.g. `/api/layouts/` would now get a 404.
- `@MockBean`/`@SpyBean` are deprecated in Spring Boot 3.4+ in favour of `@MockitoBean`/`@MockitoSpyBean`. Left
  as-is to keep the diff minimal; they still function on 3.5.x.
- The database is in-memory H2 with Hibernate-generated DDL, so there is no schema migration to run and no
  persisted data to convert. A deployment backed by a persistent database would need its schema compared against
  the Hibernate 6 generated DDL.
- Java 17 is now required to build and run this module.

## Rollback
Revert the migration commit (or merge commit) on this branch; nothing outside `layout-server/` was modified and
no data migration was performed, so a revert restores the Java 11 / Spring Boot 2.7.16 build exactly. Reverting
also requires the runtime to be Java 11+ only, which is unchanged.
