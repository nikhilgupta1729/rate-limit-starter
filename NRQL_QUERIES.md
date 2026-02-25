# New Relic NRQL Queries for Rate Limiting

Use these queries in New Relic Query (NRQL) for dashboards and alerts. All attributes use the **ratelimit.** prefix (lowercase).

## Transaction attributes (APM)

On every rate-limited request: `ratelimit.clientId`, `ratelimit.userId`, `ratelimit.ip`, `ratelimit.api`, `ratelimit.ruleName`, `ratelimit.ruleType`, `ratelimit.limitConfigured`, `ratelimit.remainingQuota`, `ratelimit.windowSeconds`, `ratelimit.status`, `ratelimit.mode`, `ratelimit.latencyMs`. Transaction name is `RateLimit/{ruleName}`.

## Custom event: `RateLimitEvent`

Emitted when **BLOCKED** (429) or **VIOLATION_MONITOR** (limit exceeded in MONITOR mode; request still allowed). Not emitted for PASSED. Three states: `ratelimit.status` = PASSED | VIOLATION_MONITOR | BLOCKED.

## Custom metrics

- `Custom/RateLimit/Blocked` – count when blocked (429, ENFORCE)
- `Custom/RateLimit/Passed` – count when allowed
- `Custom/RateLimit/MonitorViolation` – count when limit exceeded in MONITOR mode (no 429)
- `Custom/RateLimit/LatencyMs` – duration of rate limit check in ms

---

### Count blocked in last 1 hour

```nrql
SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' SINCE 1 hour ago
```

Using custom metric:

```nrql
SELECT sum(count) FROM Metric WHERE metricName = 'Custom/RateLimit/Blocked' SINCE 1 hour ago
```

---

### Blocked by ruleName

```nrql
SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.ruleName SINCE 1 hour ago
```

---

### Blocked by clientId

```nrql
SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.clientId SINCE 1 hour ago
```

---

### Blocked by API

```nrql
SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.api SINCE 1 hour ago
```

---

### Pass vs block vs monitor violation timeseries

```nrql
SELECT sum(count) FROM Metric 
WHERE metricName IN ('Custom/RateLimit/Passed', 'Custom/RateLimit/Blocked', 'Custom/RateLimit/MonitorViolation') 
FACET metricName 
TIMESERIES 1 minute 
SINCE 1 hour ago
```

Or from transaction attributes:

```nrql
SELECT filter(count(*), WHERE ratelimit.status = 'PASSED') AS passed,
       filter(count(*), WHERE ratelimit.status = 'BLOCKED') AS blocked,
       filter(count(*), WHERE ratelimit.status = 'VIOLATION_MONITOR') AS monitor_violation
FROM Transaction
WHERE ratelimit.ruleName IS NOT NULL
TIMESERIES 1 minute
SINCE 1 hour ago
```

---

### Rate of 429 per minute

```nrql
SELECT rate(sum(count), 1 minute) FROM Metric 
WHERE metricName = 'Custom/RateLimit/Blocked' 
TIMESERIES 1 minute 
SINCE 1 hour ago
```

---

### Top IPs blocked

```nrql
SELECT count(*) FROM RateLimitEvent 
WHERE ratelimit.status = 'BLOCKED' 
FACET ratelimit.ip 
LIMIT 20 
SINCE 24 hours ago
```

---

### Top clients blocked

```nrql
SELECT count(*) FROM RateLimitEvent 
WHERE ratelimit.status = 'BLOCKED' 
FACET ratelimit.clientId 
LIMIT 20 
SINCE 24 hours ago
```

---

### Remaining quota distribution (from events; BLOCKED only)

```nrql
SELECT histogram(ratelimit.remainingQuota, 10, 5) FROM RateLimitEvent 
WHERE ratelimit.status = 'BLOCKED' 
SINCE 1 hour ago
```

---

### Rate limit check latency (Custom/RateLimit/LatencyMs)

```nrql
SELECT average(value) AS avg_ms, max(value) AS max_ms
FROM Metric
WHERE metricName = 'Custom/RateLimit/LatencyMs'
SINCE 1 hour ago
```

Timeseries of latency:

```nrql
SELECT average(value) FROM Metric
WHERE metricName = 'Custom/RateLimit/LatencyMs'
TIMESERIES 1 minute
SINCE 1 hour ago
```

---

## MONITOR mode visibility

### Monitor violations count (limit exceeded but request allowed)

```nrql
SELECT count(*) 
FROM RateLimitEvent 
WHERE ratelimit.status = 'VIOLATION_MONITOR' 
SINCE 1 hour ago
```

### Compare enforce vs monitor (event breakdown by status)

```nrql
SELECT count(*) 
FROM RateLimitEvent 
FACET ratelimit.status 
SINCE 1 hour ago
```

### If we enforce today, how many would break? (monitor violations in last 24h)

```nrql
SELECT count(*) 
FROM RateLimitEvent 
WHERE ratelimit.status = 'VIOLATION_MONITOR'
SINCE 24 hours ago
```

### Top rules violated in monitor mode

```nrql
SELECT count(*) 
FROM RateLimitEvent 
WHERE ratelimit.status = 'VIOLATION_MONITOR'
FACET ratelimit.ruleName
SINCE 1 hour ago
```

### Pass vs violation vs block (from transactions)

```nrql
SELECT filter(count(*), WHERE ratelimit.status = 'PASSED') AS passed,
       filter(count(*), WHERE ratelimit.status = 'VIOLATION_MONITOR') AS monitor_violation,
       filter(count(*), WHERE ratelimit.status = 'BLOCKED') AS blocked
FROM Transaction
WHERE ratelimit.ruleName IS NOT NULL
TIMESERIES 1 minute
SINCE 1 hour ago
```
