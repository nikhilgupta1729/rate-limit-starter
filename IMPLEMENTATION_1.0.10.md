# Rate Limit Starter 1.0.10 – API Rule Matching Fix

## Root Cause

1. **Spring Boot YAML map key normalization** – Keys like `"GET /api/v1/users/kycstatus"` were normalized (slashes removed), so rules never matched.
2. **Filter runs before DispatcherServlet** – `HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE` is set only after handler resolution, so it was always null in the Filter.

## Changes Implemented

### 1. RequestContextExtractor – API extraction

- Uses `HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE` when present.
- Fallback to `request.getRequestURI()` when attribute is null.
- Returns `"METHOD path"` (e.g. `GET /api/v1/users/kycstatus`).
- Normalizes: trim, remove trailing slash, strip query params.

### 2. RateLimitInterceptor (new)

- Runs after handler resolution so `BEST_MATCHING_PATTERN_ATTRIBUTE` is available.
- Same logic as `RateLimitFilter` but as `HandlerInterceptor`.
- Registered via `RateLimitWebMvcConfigurer` when `rate-limiting.use-interceptor=true` (default).

### 3. Filter vs Interceptor

- **Default:** Interceptor is used (`use-interceptor=true`).
- **Fallback:** Set `rate-limiting.use-interceptor=false` to use the Filter (pattern attribute will be null; falls back to request URI).

### 4. RateLimitRule – API matching

- Uses `normalizeApiForMatching()` (trim, trailing slash, no query params).
- Keeps slashes for bracket notation keys.

### 5. RateLimitRuleMatcher – API rules

- Keeps API identifiers as-is (bracket notation).
- `stripBrackets()` removes `[` and `]` from keys if present.

### 6. PathMatcherUtil (new)

- `normalizePath()` and `shouldSkip()` for skip patterns.

## YAML Configuration (Bracket Notation)

```yaml
rate-limiting:
  enabled: true
  use-interceptor: true   # default; use interceptor for accurate API matching
  apis:
    "[GET /api/v1/users/kycstatus]":
      capacity: 1800
      refillRate: "1800/min"
    "[GET /api/v1/users/identity/abha]":
      capacity: 1500
      refillRate: "1500/min"
    "all":
      capacity: 400
      refillRate: "400/min"
```

## Deployment

```bash
cd rate-limit-starter
mvn versions:set -DnewVersion=1.0.10
mvn clean deploy -Dmaven.test.skip=true
```

## central-kyc Update

In `pom.xml`:

```xml
<dependency>
  <groupId>com.example</groupId>
  <artifactId>rate-limit-starter</artifactId>
  <version>1.0.10</version>
</dependency>
```

In `application-uat.yml` (or relevant profile):

```yaml
rate-limiting:
  use-interceptor: true
  apis:
    "[GET /api/v1/users/kycstatus]":
      capacity: 1800
      refillRate: "1800/min"
    "[GET /api/v1/users/identity/abha]":
      capacity: 1500
      refillRate: "1500/min"
    "all":
      capacity: 400
      refillRate: "400/min"
```

## Expected New Relic Result

- `ratelimit.api` = `GET /api/v1/users/kycstatus`
- `ratelimit.ruleName` = `API:GET /api/v1/users/kycstatus`

Instead of:

- `ratelimit.ruleName` = `API:all`
