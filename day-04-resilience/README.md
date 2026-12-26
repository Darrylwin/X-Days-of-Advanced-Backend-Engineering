# Day 4: One slow dependency

A shipping-quote API calls a carrier's API. The carrier does not go down: it gets slow.
A dead dependency fails in milliseconds and frees the thread. A slow one holds the thread, and a
server only has so many. When they are all held, every endpoint is stuck, even those that never
call the carrier.

## Three strategies, selected by Spring profile

| Profile     | What it does                          | What you see                                                                 |
|-------------|---------------------------------------|------------------------------------------------------------------------------|
| `naive`     | no timeout                            | `/ping`, which calls nobody, freezes too                                     |
| `timeout`   | gives up after the read timeout       | threads come back sooner, but every request still hits the carrier           |
| `resilient` | timeouts + bulkhead + circuit breaker | `/ping` stays fast, calls are refused immediately, the carrier is left alone |

- **Bulkhead**: at most N calls to the carrier at the same time. The extra ones are refused at once.
- **Circuit breaker**: CLOSED (calls go through, failures are counted), OPEN (calls are refused without
  reaching the carrier), HALF_OPEN (a few probe calls decide whether to close again).

## Run it

`./scripts/compare.sh` runs the three strategies one after the other against a fake carrier.
`./scripts/compare.sh naive` runs only the problem.

Requirements: Java 17, Maven, `curl`, `jq`. No Docker. Set `NO_COLOR=1` to disable colors,
`PORT` and `CARRIER_PORT` to change the ports.

## Tests

`mvn test`.

## Limits

- The state of the circuit lives in each instance: with three instances, each one has to discover the outage itself.
- The thresholds need tuning. Too sensitive and the circuit opens for nothing, too lenient and it protects nothing.
- Failing fast is a choice: here the API answers 503. A fallback value would hide the problem and can lie.
- There is no retry on purpose. Retrying a struggling dependency multiplies the load on it, and a retry is only safe on
  an idempotent call (see Day 1).
- Timeouts must shrink along a call chain: if A calls B which calls C, A's timeout must be longer than B's.
- Tomcat is limited to 20 threads to make the saturation reproducible. The default is 200: same mechanism, more load
  needed.