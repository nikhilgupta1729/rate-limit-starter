# How to See Rate Limit Data in New Relic

## Prerequisites

1. **New Relic Java agent** must be running in your app (e.g. central-kyc).  
   - Agent JAR and `newrelic.yml` in the run path, or `-javaagent:newrelic.jar` at startup.  
   - Without the agent, the rate-limit starter still calls the New Relic API but no data is sent to New Relic.

2. **Data will appear** under the same **New Relic account** and **application** name that the agent reports.

---

## Where to Look in New Relic

### 1. Run NRQL queries (Query your data)

1. In **New Relic One**, go to **Query your data** (or search for “NRQL”).
2. Choose your **account** and set the time range (e.g. “Last 1 hour”).
3. Paste any NRQL from **NRQL_QUERIES.md** and run.

**Examples to try first:**

- **Total blocked (429) in last hour:**
  ```nrql
  SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' SINCE 1 hour ago
  ```

- **Blocked by rule (which rule triggered):**
  ```nrql
  SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.ruleName SINCE 1 hour ago
  ```

- **Blocked by client:**
  ```nrql
  SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.clientId SINCE 1 hour ago
  ```

- **Pass vs block over time (timeseries):**
  ```nrql
  SELECT sum(count) FROM Metric
  WHERE metricName IN ('Custom/RateLimit/Passed', 'Custom/RateLimit/Blocked')
  FACET metricName
  TIMESERIES 1 minute
  SINCE 1 hour ago
  ```

More queries are in **NRQL_QUERIES.md**.

---

### 2. APM – Transactions

- Go to **APM → Your application (e.g. KYCService) → Transactions**.
- Transaction names are **`RateLimit/{ruleName}`** (e.g. `RateLimit/CLIENT:basic-client`), not raw URIs, to avoid cardinality explosion.
- Click a transaction to see **custom attributes** (all prefixed **ratelimit.**):  
  `ratelimit.clientId`, `ratelimit.api`, `ratelimit.ruleName`, `ratelimit.windowSeconds`, `ratelimit.status`, etc.

This shows rate-limit context on each request that went through the filter.

---

### 3. Create a Rate Limit dashboard

1. Go to **Dashboards** (or **Visualization → Dashboards**) and click **Create a dashboard**.
2. Name it (e.g. “Rate limiting”).
3. **Add a widget** for each chart below.

| What you want              | Widget type   | NRQL |
|----------------------------|---------------|------|
| Total blocked (number)     | Billboard / Query value | `SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' SINCE 1 hour ago` |
| Blocked by rule (breakdown) | Pie or Bar    | `SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.ruleName SINCE 1 hour ago` |
| Blocked by client (top)    | Bar / Table   | `SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.clientId LIMIT 10 SINCE 24 hours ago` |
| Blocked by API (top)       | Bar / Table   | `SELECT count(*) FROM RateLimitEvent WHERE ratelimit.status = 'BLOCKED' FACET ratelimit.api LIMIT 10 SINCE 24 hours ago` |
| Pass vs block over time    | Line chart    | `SELECT sum(count) FROM Metric WHERE metricName IN ('Custom/RateLimit/Passed', 'Custom/RateLimit/Blocked') FACET metricName TIMESERIES 1 minute SINCE 1 hour ago` |
| 429 rate over time         | Line chart    | `SELECT sum(count) FROM Metric WHERE metricName = 'Custom/RateLimit/Blocked' TIMESERIES 1 minute SINCE 1 hour ago` |
| Rate limit latency (avg)   | Billboard     | `SELECT average(value) FROM Metric WHERE metricName = 'Custom/RateLimit/LatencyMs' SINCE 1 hour ago` |

4. For each widget: choose **Add to dashboard → Query (NRQL)**, paste the NRQL, pick the chart type and time range, then save.

---

## Data we send (reminder)

| Type                 | When / Where |
|----------------------|--------------|
| **Custom event** `RateLimitEvent` | Only when a request is **blocked** (429). |
| **Custom metrics**   | `Custom/RateLimit/Blocked`, `Custom/RateLimit/Passed`, `Custom/RateLimit/LatencyMs` (check duration in ms). |
| **Transaction attributes** | On every request: `ratelimit.clientId`, `ratelimit.api`, `ratelimit.ruleName`, `ratelimit.windowSeconds`, `ratelimit.status`, etc. (lowercase prefix). |
| **Transaction name** | `RateLimit/{ruleName}` (e.g. `RateLimit/CLIENT:basic-client`) to avoid URI cardinality. |
| **APM Errors** | When blocked, `RateLimitExceededException` is reported so 429s appear as a distinct error class. |

If you don’t see data: confirm the Java agent is installed and reporting to the same account/app, and that traffic has hit the rate limit filter (and generated some blocks if you’re looking at `RateLimitEvent` or Blocked metric).
