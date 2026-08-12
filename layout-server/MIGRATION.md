# layout-server: Java 11 / Spring Boot 2.7 → Java 17 / Spring Boot 3.5

Scope: the `layout-server` module only. No other module, and no application design, was changed.

## What changed

### Build

| | Before | After |
|---|---|---|
| Java | 11 | 17 |
| Spring Boot parent | 2.7.16 | 3.5.3 |
| Springdoc | `springdoc-openapi-ui` 1.6.12 | `springdoc-openapi-starter-webmvc-ui` 2.8.6 |
| ModelMapper | 3.1.0 | 3.2.2 |
| Hibernate (managed) | 5.6 | 6.6 |
| H2 (managed) | 2.1.x | 2.3.x |

### Namespace migration

All `javax.*` EE imports became `jakarta.*`:

- `javax.persistence` → `jakarta.persistence` (`Layout`, `Metadata`, `ApplicationLayout`, `BaseMetadata`, `ObjectNodeConverter`)
- `javax.validation` → `jakarta.validation` (`LayoutController`, `LayoutRequestDto`, `MetadataRequestDto`, `BaseMetadata`)
- `javax.servlet` → `jakarta.servlet` (`GlobalExceptionHandler`, `ErrorResponse`)

No Spring API signatures changed, so controllers, DTOs, the `ControllerAdvice` and the `ModelMapper`
configuration are otherwise untouched.

### Behavioural fix: DELETE of a missing resource

Spring Data JPA 3 no longer throws `EmptyResultDataAccessException` from
`CrudRepository.deleteById` when the id does not exist — it is a silent no-op. Both delete paths
relied on that exception to produce a 404, so under Spring Boot 3 they returned 204 for unknown ids.
`LayoutService.deleteLayout` and `ApplicationLayoutService.deleteApplicationLayout` now check
`existsById` first and throw `NoSuchElementException` (the existing `catch` is kept as a safety net),
which restores the pre-migration `404` + `No layout found for user: …` / `Layout with ID '…' not found`
responses.

## Accepted response-text differences

Statuses, bodies and shapes are unchanged. Two `messages`/`errorMessage` strings are produced by the
framework, not by this module, and Spring 6 rewrote them. Existing assertions were updated to the new
text:

| Case | Before | After |
|---|---|---|
| Missing `username` header | `Required request header 'username' for method parameter type String is not present` | `Required header 'username' is not present.` |
| Invalid UUID path variable | `Failed to convert value … ; nested exception is java.lang.IllegalArgumentException: Invalid UUID string: invalidUUID` | `Method parameter 'id': Failed to convert value … ; Invalid UUID string: invalidUUID` |
| Malformed JSON body | `JSON parse error: … ; nested exception is com.fasterxml.jackson… at [Source: …]` | `JSON parse error: …` (Spring 6 no longer appends the nested cause / source location) |

Clients that match on HTTP status or on the JSON envelope (`timestamp`, `status`, `error`,
`messages`, `path`) are unaffected. A client string-matching on the messages above would need to
adapt; reproducing the old strings would require hand-written handlers for framework exceptions and
was judged worse than accepting the new text.

## Hibernate 6 / H2 notes

- The JSON payloads are still stored via `ObjectNodeConverter` (`AttributeConverter<ObjectNode, String>`)
  into a `columnDefinition = "JSON"` column, and UUID ids into `BINARY(16)`. Both round-trip correctly
  on Hibernate 6 + H2 2.3; no mapping change was needed.
- `BaseMetadata.screenshot` remains `@Lob String`, i.e. a CLOB. Round-tripping a 100k character
  screenshot is now covered by a test.
- The `NON_KEYWORDS=GROUP,USER` setting on the H2 URLs (`application.properties` and
  `application-test.properties`) is still required: `Metadata` maps columns named `group` and `user`,
  which are reserved words in H2 2.x. Removing it breaks schema creation.
- `spring.jpa.database-platform=org.hibernate.dialect.H2Dialect` is still valid in Hibernate 6 and was
  left in place.

## Springdoc

`springdoc-openapi-ui` (1.x) does not support Spring Boot 3; it was replaced by
`springdoc-openapi-starter-webmvc-ui` 2.8.6. `springdoc.swagger-ui.path=/swagger` keeps working, so
Swagger UI stays on `http://localhost:8081/api/swagger`. The generated document is now OpenAPI 3.1.0
(1.x emitted 3.0.1) — a spec-version bump inherent to Springdoc 2, not an API change.

## Added tests

`src/test/java/org/finos/vuu/layoutserver/integration/MigrationRegressionTest.java` covers the
areas the pre-existing suite did not protect:

- `/v3/api-docs` responds and still describes every layout/application-layout path.
- `/swagger` still redirects to the Swagger UI.
- Large `@Lob` screenshot and nested JSON definition round-trip through H2 and back out of the REST API.
- Application-layout definition round-trips through H2.
- `Metadata`'s reserved-word columns (`group`, `user`) stay queryable.

`LayoutServiceTest` / `ApplicationLayoutServiceTest` gained cases asserting that deleting a missing
entity throws and does **not** call `deleteById`.

## Commands

```sh
# from the repo root (Java 17 required on PATH)
./mvnw -f layout-server/pom.xml clean verify      # compile + full test suite
./mvnw -f layout-server/pom.xml spring-boot:run   # run on http://localhost:8081/api
```

Evidence from this migration: `Tests run: 92, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`
(85 pre-existing plus 7 added). Manual smoke test against the packaged jar: `GET /api/swagger` → 302
to Swagger UI (200), `GET /api/v3/api-docs` → 200, `PUT /api/application-layouts` → 201,
`GET` → persisted layout, `DELETE` → 204, second `DELETE` → 404 with the expected error body.

## Risks

- **Toolchain**: the module now requires JDK 17 to build and run. Other modules in the repo still
  target Java 11; JDK 17 compiles them, but any pipeline pinned to JDK 11 will fail on `layout-server`.
- **Error-message text**: see the table above.
- **Hibernate 6 DDL/type inference**: schema is generated at startup against in-memory H2, so drift
  surfaces immediately in the test suite rather than in production data. A persistent database would
  need a schema review before pointing this build at it.
- **Springdoc 2 / OpenAPI 3.1**: generated-spec consumers (codegen) should regenerate.
- **Transitive versions**: Jackson, Tomcat 10.1, H2 and Hibernate all moved with the parent, and
  Tomcat 10.1 is stricter about malformed URLs/headers than Tomcat 9.

## Rollback

The migration is a single self-contained change set; revert the merge commit (or the PR) to return to
Java 11 / Spring Boot 2.7.16 — nothing outside `layout-server` was touched, and no persisted schema
or data migration is involved (the database is in-memory and recreated at startup). If a partial
rollback is needed, the pieces are independent: the `pom.xml` version bumps, the mechanical
`javax` → `jakarta` rename, the `existsById` delete pre-check, and the test-assertion updates. Note
that the delete pre-check is also correct on Spring Boot 2.7, so it can stay if only the platform bump
is reverted.
