# Design notes & trade-offs

This document explains the "why" behind the implementation. It is intentionally
written the way you would defend these choices in a system-design interview.

## 1. Requirements & shape of the system

- Extremely **read-heavy** (redirects ≫ creates, often 100:1+).
- Redirects must be **low-latency** and **highly available**.
- Codes must be **short**, **unique**, and ideally not trivially enumerable.
- Analytics are valuable but must **never slow down or break** redirects.

These properties drive the big decisions: aggressive caching, cheap unique-id
generation, asynchronous analytics, and stateless app instances.

## 2. Short-code generation

Short code = `Base62(offset + n)` where `n` comes from an `IdGenerator`. The
offset (62^6) guarantees codes start at 7 characters.

Strategies and trade-offs:

- **DB sequence (default, `db`)** - `SELECT nextval(...)` per create. Dead simple
  and correct, but one DB round-trip per write and ids are sequential (somewhat
  guessable).
- **KGS (`kgs`)** - each instance reserves a block of ids via a single Redis
  `INCRBY block_size`, then serves them from memory. Coordination drops to ~one
  round-trip per `block_size` creates while staying globally unique. Crash =
  skipped ids (harmless). To migrate from `db` to `kgs`, seed the Redis counter
  above the sequence's current value so ranges never overlap.
- **Rejected: hash(longUrl) → Base62** - needs collision handling/retries and
  makes per-user/custom mapping awkward.
- **Rejected: Snowflake** - great for distributed ids but yields longer codes than
  necessary for this use case.

Why not expose the DB primary key directly? The `url_mapping.id` identity column
is independent from the code-generation counter, which keeps custom aliases
(which have no numeric id) and generated codes in one table cleanly.

## 3. Redirect semantics: 302 vs 301

We return **302 Found**. A 301 is cacheable by browsers/proxies and would make
subsequent visits skip our service entirely - great for latency, fatal for
analytics. 302 keeps every click observable. The cost (a network hop per click)
is mitigated by the cache making each hop cheap. This is configurable in spirit;
the trade-off is documented so the reader can flip it for a pure-latency use case.

## 4. Caching (the read path)

Two tiers:

- **L1 - Caffeine** (in-process): nanosecond lookups, bounded by size + TTL,
  lock-free reads. Absorbs the hottest codes per instance.
- **L2 - Redis** (shared): survives instance restarts and is shared across the
  fleet, so a miss on one instance benefits all.

Additional decisions:

- **Negative caching**: bogus/expired codes are remembered briefly so a flood of
  404s can't hammer Postgres. Negative TTL is short to limit staleness.
- **Expiry correctness**: the cached value encodes `expiresAtMillis|longUrl`, so
  expiry is enforced at *read time* regardless of cache TTL - we never serve an
  expired link from cache.
- **Fail-open Redis**: every Redis call is wrapped; a Redis blip degrades to a DB
  hit instead of an error.
- The hand-rolled `LruCache` (LinkedHashMap in access order) is included to show
  the underlying mechanism - a hashmap for O(1) lookup plus a doubly-linked list
  for O(1) recency/eviction. Caffeine supersedes it in production.

## 5. Custom aliases & the Bloom filter

Custom aliases risk collisions. A **Guava Bloom filter** over existing codes lets
us answer "definitely new?" in memory. A negative is definitive (no false
negatives), so we skip the DB existence query for the common case; a positive
might be a false positive, so we confirm against the DB. The unique constraint on
`short_code` remains the source of truth, so the filter is a pure optimisation and
can never cause incorrect behaviour. Reserved words (e.g. `api`, `actuator`) are
rejected to avoid shadowing framework routes.

## 6. Rate limiting

A **token-bucket** implemented as a single **Redis Lua script**. Running it as one
script makes the read-modify-write **atomic**, which is what makes the limiter
correct when many instances share a bucket. Buckets are keyed by `X-API-Key` when
present, else client IP (honouring `X-Forwarded-For`). On exhaustion we return
`429` with `X-RateLimit-Limit`, `X-RateLimit-Remaining` and `Retry-After`.

Trade-off: the limiter is **fail-open** - if Redis is unreachable we allow the
request rather than take down the API. For a security-critical endpoint you might
choose fail-closed instead.

## 7. Analytics pipeline

Redirects publish a `ClickEvent` to Kafka **fire-and-forget**; failures are logged,
never propagated. A consumer aggregates clicks into `url_stats` using an atomic
`INSERT ... ON CONFLICT DO UPDATE` upsert, so concurrent consumers can't lose
updates. This decouples write throughput on the redirect path from analytics and
lets the counting scale independently (partitions + consumer group).

`url_stats` is intentionally separate from `url_mapping`: the hot redirect read
touches only `url_mapping` (and usually just the cache), while high-frequency
counter writes land on a different table.

## 8. Sharding & scaling the data tier

The reference deployment uses a single Postgres, but the **`ConsistentHashRing`**
shows exactly how to partition by `short_code`:

- Each shard is placed at `virtual_nodes` points on a 64-bit ring (murmur3).
- A code maps to the first shard clockwise of its hash.
- Adding/removing a shard remaps only ~`1/N` of keys (the arcs owned by that
  shard), unlike `hash % N` which reshuffles almost everything.
- Virtual nodes smooth out load imbalance across physical shards.

`GET /api/v1/admin/shard/{code}` demonstrates the routing live. Beyond sharding,
the obvious scaling levers are **read replicas** (the workload is read-heavy and
the cache already shields most reads) and running many **stateless app instances**
behind a load balancer (all shared state lives in Postgres/Redis/Kafka).

## 9. Schema & migrations

Flyway owns the schema (`ddl-auto: none`) - migrations are the single source of
truth, never Hibernate. `url_mapping` has a unique index on `short_code`; a
partial index on `expires_at` keeps expiry sweeps cheap.

## 10. Failure modes (summary)

- **Redis down**: cache degrades to DB; rate limiter fails open; KGS id generation
  is impacted (switch to `db` strategy).
- **Kafka down**: redirects still work; click events are dropped (logged).
- **Postgres down**: writes and uncached reads fail (the irreducible dependency);
  cached redirects can still succeed from L1/L2.

## 11. What I'd do next

- Cap-to-expiry on cache TTL to bound memory for short-lived links.
- Per-user ownership/auth and quota.
- Geo/referrer/device enrichment in the analytics consumer.
- Real multi-shard datasource routing + a migration/rebalancing tool.
