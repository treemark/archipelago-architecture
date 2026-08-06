# core/spring/pagination

JPA-agnostic server-side contract for offset/sort paginated APIs.

## Purpose

Defines the wire shape every paginated endpoint in the framework speaks:

- `PaginationRequest` — `{ start, pageSize, List<SortBy { columnName, ascending }> }`
- `PaginationResponse<T>` — `{ items: List<T>, totalCount: long }`
- `PaginationMapper` — converts `PaginationRequest` to Spring `Pageable`,
  and adapts a list + totalCount to a `PaginationResponse`.
- `PaginationValidationException` — thrown on invalid `start` / `pageSize`.

## What this module is NOT

- **No JPA.** This module never imports `jakarta.persistence` or
  `org.springframework.data.domain.Page`. Adapting a JPA `Page<T>` to a
  `PaginationResponse<T>` is a one-liner in the caller:

  ```java
  Page<SeaShellRow> page = seaShellRepository.findPage(pageable);
  return new PaginationResponse<>(page.getContent(), page.getTotalElements());
  ```

  The split keeps `archipelago.spring-lib` free of JPA — see
  `build-plugin/.../spring/SpringLibPlugin.groovy`. Libraries that do
  not use JPA are not forced to drag it in.

- **No Spring Web / controllers.** Controller-layer concerns (request
  bodies, response entities, validation annotations) belong to the
  consuming `archipelago.spring-service` module. This lib speaks
  domain types only.

- **No ORM-specific sort. **The mapper passes column names through to
  Spring Data, which forwards them to the underlying repository. An
  unknown column will fail at query time, not silently — this is
  intentional, so a typo in a UI sort header surfaces in development
  rather than as a confusing empty result in production.

## Usage

```java
PaginationRequest req = new PaginationRequest();
req.setStart(20);
req.setPageSize(10);
req.setSortBy(List.of(new SortBy("species", true), new SortBy("discoveredAt", false)));

Pageable pageable = PaginationMapper.toPageable(req);
// pageable = PageRequest.of(2, 10, Sort by species ASC, then discoveredAt DESC)

PaginationResponse<SeaShellRow> response =
    PaginationMapper.toResponse(rows, totalCount);
```

## Versioning

This module follows the framework's standard library-versioning
convention via `archipelago.spring-lib`. Bump the version in
`gradle.properties` per the release guide.
