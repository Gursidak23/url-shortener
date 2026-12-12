# URL Shortener (Java 17 + Spring Boot)

A production-minded, horizontally-scalable URL shortener built to demonstrate
real systems-design depth: deliberate data-structure choices, distributed-systems
patterns, and operational maturity (tests, metrics, dashboards, CI).

It is **API-only** and built in independent phases, so every layer can be run and
demoed on its own. See [`DESIGN.md`](DESIGN.md) for the engineering trade-offs
behind each decision.

## Highlights

- **Base62 short codes** generated from a numeric id, offset so codes are >= 7
  characters (62^7 ≈ 3.5 trillion keys).
- **Pluggable id generation** (`app.idgen.strategy`): a Postgres **sequence**, or
  a **Key Generation Service (KGS)** that reserves id blocks from Redis with one
  `INCRBY` per block to cut coordination cost.
- **Two-tier cache** for the redirect hot path: in-process **Caffeine (L1)** +
  **Redis (L2)**, with **negative caching** and read-time expiry. A hand-rolled
  `LruCache` documents the underlying data structure.
- **Custom aliases** guarded by a **Guava Bloom filter** so the DB is only queried
  when a collision is actually possible.
- **Distributed rate limiting** via an atomic **Redis + Lua token bucket**
  (per API key or client IP), returning `429` with `X-RateLimit-*` / `Retry-After`.
- **Asynchronous analytics**: redirects publish `ClickEvent`s to **Kafka**; a
  consumer aggregates click counts into `url_stats` with an atomic upsert.
- **Sharding design**: a `ConsistentHashRing` (virtual nodes) partitions codes
  across shards with minimal key movement when topology changes.
- **Observability**: Spring Actuator + Micrometer → Prometheus → Grafana
  (provisioned datasource + dashboard).
- **Built-in web app ("Compression Engine")** at `/`: shorten a URL and watch
  it go through an animated press that only finishes when the server confirms the
  link. You can then manage links (search, filter, sort, copy, delete) and open
  a link's page to see daily clicks, referrers, devices, browsers, a QR code, and
  a form to edit the destination or expiry. Every link gets a geometric
  mark derived from its code. See [Web app](#web-app).
- **Runs with no Docker by default**: the default `local` profile needs no Docker
  and no installed services (embedded Postgres, in-memory rate limiter, L1-only
  cache, synchronous analytics), so a plain `mvn spring-boot:run` just works.
- **Tests**: JUnit unit tests + Testcontainers integration tests (Postgres,
  Redis, Kafka); GitHub Actions CI runs `mvn verify`.

## Architecture

```mermaid
flowchart LR
    Client["API consumer"]
    subgraph app [Spring Boot app - stateless, scalable]
        RateLimiter["Rate limiter (Redis Lua)"]
        ShortenAPI["POST /api/v1/urls"]
        RedirectAPI["GET /{shortCode}"]
        StatsAPI["GET /api/v1/stats/{code}"]
        IdGen["IdGenerator (DbSeq | KGS)"]
        Cache["Cache (Caffeine L1 + Redis L2)"]
    end
    Redis[("Redis: cache + KGS counter + rate limits")]
    Postgres[("PostgreSQL: url_mapping + url_stats")]
    Kafka[["Kafka: click-events"]]
    Consumer["Analytics consumer"]

    Client --> RateLimiter
    RateLimiter --> ShortenAPI
    RateLimiter --> RedirectAPI
    ShortenAPI --> IdGen
    IdGen -->|"reserve id block"| Redis
    ShortenAPI --> Postgres
    RedirectAPI --> Cache
    Cache -->|"L1/L2 miss"| Postgres
    Cache --> Redis
    RedirectAPI -->|"async click event"| Kafka
    Kafka --> Consumer
    Consumer --> Postgres
    StatsAPI --> Postgres
```

## Tech stack

Java 17, Spring Boot 3.3 (Web, Data JPA, Validation, Actuator), PostgreSQL,
Redis (Lettuce), Kafka (KRaft), Flyway, Caffeine, Guava, springdoc-openapi,
Micrometer/Prometheus/Grafana, Testcontainers, k6.

## Getting started

### Prerequisites

- JDK 17 and Maven 3.9+
- Docker Desktop is **optional** - it is only needed for the full stack (real
  Redis, Kafka, Prometheus, Grafana) and the Testcontainers integration tests.

### Option A - Run without Docker (default; recommended for local dev)

The default `local` profile needs no Docker and no installed services. It starts
an **embedded PostgreSQL** in-process, uses an in-memory rate limiter and an
L1-only cache (no Redis), and records click analytics synchronously (no Kafka):

```bash
mvn spring-boot:run
```

Or use a helper launcher that starts the app and opens the dashboard once healthy:

- macOS / Linux: `./run.sh`
- Windows (PowerShell): `./run.ps1`
- Windows (cmd.exe): `run.cmd` - use this if PowerShell blocks script execution.

> If PowerShell reports that "running scripts is disabled on this system", either
> use `run.cmd` or run `powershell -ExecutionPolicy Bypass -File run.ps1`.

The first run downloads a small PostgreSQL binary (cached for later runs), so the
first boot takes ~30s. Open http://localhost:8080 once you see
`Started UrlShortenerApplication` in the log.

The web app opens on a sign-in screen (see [Security](#security)). Create an account
there, or sign in as the admin: `user` unless you set `SPRING_SECURITY_USER_NAME`,
with `SPRING_SECURITY_USER_PASSWORD`, or the password printed in the log line
`No SPRING_SECURITY_USER_PASSWORD set. Admin 'user' password for this run: ...`.

### Option B - Full stack with Docker

Start the backing services, then run the app against them with the `full` profile
(real Postgres, Redis and Kafka on localhost):

```bash
docker compose up -d   # Postgres 5432, Redis 6379, Kafka 9092, Prometheus 9090, Grafana 3000
mvn spring-boot:run "-Dspring-boot.run.profiles=full"
```

On macOS / Linux, `FULL_STACK=1 ./run.sh` does both steps for you.

### Then open

- Web dashboard: http://localhost:8080/
- API docs (Swagger UI): http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- Prometheus scrape: http://localhost:8080/actuator/prometheus

### 3) Try it

The API needs an account. Scripts send it with every request as `-u name:password`
(any account works; the examples use the admin).

```bash
AUTH='user:your-admin-password'

# Create a short URL
curl -u "$AUTH" -s -X POST http://localhost:8080/api/v1/urls \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/some/long/path"}'

# -> {"shortCode":"1Az9...","shortUrl":"http://localhost:8080/1Az9...", ...}

# Follow the redirect (note the 302 + Location header)
curl -i http://localhost:8080/1Az9...

# Custom alias
curl -u "$AUTH" -s -X POST http://localhost:8080/api/v1/urls \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com","customAlias":"mybrand"}'

# List recent links, newest first (also powers the web dashboard)
curl -u "$AUTH" -s http://localhost:8080/api/v1/urls

# Analytics for a code
curl -u "$AUTH" -s http://localhost:8080/api/v1/stats/mybrand

# Daily clicks + referrer / device / browser breakdowns (days: 1-90)
curl -u "$AUTH" -s "http://localhost:8080/api/v1/stats/mybrand/activity?days=30"

# Change the destination and/or expiry (the short code never changes)
curl -u "$AUTH" -s -X PATCH http://localhost:8080/api/v1/urls/mybrand \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/new","removeExpiry":true}'

# QR code for the short URL (SVG)
curl -u "$AUTH" -s http://localhost:8080/api/v1/urls/mybrand/qr > mybrand.svg

# Delete a link together with its click history (204)
curl -u "$AUTH" -s -X DELETE http://localhost:8080/api/v1/urls/mybrand

# Which shard owns a code (consistent hashing demo)
curl -u "$AUTH" -s http://localhost:8080/api/v1/admin/shard/mybrand
```

## Web app

Plain ES modules served from `src/main/resources/static` (no build step, no
frontend dependencies):

| File | Role |
|---|---|
| `js/engine.js` | The compression machine: plates, URL tape, token. Animation only; the caller drives it from real request outcomes |
| `js/compress.js` | Create flow: validation, advanced options (alias, expiry, UTM tags), result actions |
| `js/links.js` | Link list: search, filter, sort, two-step delete |
| `js/detail.js` | Link page: activity chart, breakdowns, edit form, QR |
| `js/identity.js` | Deterministic geometric mark per short code (FNV-1a hash, four families) |
| `js/sound.js` | Optional Web Audio press sound, off by default |
| `css/app.css` | Design tokens and all styles |

Routes live in the URL hash (`#/links`, `#/links/<code>`) because any
single-segment path such as `/links` matches the short-code redirect.

The engine's plates begin closing as the request is sent, and the request is
never delayed to fit the animation. The token appears only after a `201`. Any
error opens the plates again, keeps the input and explains what went wrong. With
`prefers-reduced-motion` the machine skips straight to its final state.

What is shown is only what the backend records. Per-click data (day, referrer
host, coarse device and browser class) starts with migration `V2`; the IP and
raw User-Agent are not stored, so there is no geographic breakdown. Clicks
counted before `V2` appear in the total and are labelled as untracked in the
charts.

## Configuration

Key settings (see [`application.yml`](src/main/resources/application.yml)); all
overridable via environment variables:

- `app.base-url` - base used to build returned short URLs
- `app.idgen.strategy` - `db` (sequence) or `kgs` (Redis range counter)
- `app.idgen.kgs.block-size` - ids reserved per Redis round-trip
- `app.shortcode.offset` - numeric offset so codes are >= 7 chars
- `app.cache.l1.*`, `app.cache.l2.*` - cache sizes/TTLs and negative TTL
- `app.ratelimit.*` - `enabled`, `capacity`, `refill-per-second`, `ttl-seconds`
- `app.sharding.shards`, `app.sharding.virtual-nodes`
- `app.bloom.expected-insertions`, `app.bloom.false-positive-rate`

## Testing

```bash
mvn test     # unit tests (no Docker required)
mvn verify   # + Testcontainers integration tests (requires Docker)
```

Integration tests are annotated `@Testcontainers(disabledWithoutDocker = true)`,
so `mvn test` runs everywhere; the IT suite is skipped automatically when Docker
is unavailable.

## Load testing & benchmarks

A [k6 script](loadtest/redirect.js) drives the redirect hot path:

```bash
# For a representative benchmark against the full stack (Redis L2 cache), start
# the services first (docker compose up -d), then run with rate limiting off:
mvn spring-boot:run "-Dspring-boot.run.profiles=full" -Dspring-boot.run.arguments=--app.ratelimit.enabled=false
k6 run loadtest/redirect.js
```

Record your measured numbers here (hardware-dependent):

| Scenario                      | Throughput | p50 | p95 | p99 | Cache hit ratio |
| ----------------------------- | ---------- | --- | --- | --- | --------------- |
| Redirect, cold cache          | _TODO_     |     |     |     |                 |
| Redirect, warm cache (L1/L2)  | _TODO_     |     |     |     |                 |
| Shorten, DB sequence          | _TODO_     |     |     |     | n/a             |
| Shorten, KGS                  | _TODO_     |     |     |     | n/a             |

## Security

Anyone can follow a short link. Creating and managing links needs an account:
people sign up in the web app, and each account sees and manages **only its own
links**. Another account's link answers 404, so codes can't be probed. One admin
account sees everyone's links (with the owner's name) and alone reaches metrics
and the admin endpoints.

| Path | Access |
|---|---|
| `GET /{shortCode}` (redirects) | public |
| `GET /actuator/health` | public, status only (details for the admin) |
| the web app's files, `GET /api/v1/auth/session`, `POST /api/v1/auth/login`, `POST /api/v1/auth/signup` | public |
| `/api/v1/urls/**`, `/api/v1/stats/**`, Swagger UI | any signed-in account (own links; admin: all) |
| `/api/v1/admin/**`, `/actuator/**` (except health) | admin only |

- **Admin account:** set `SPRING_SECURITY_USER_NAME` and `SPRING_SECURITY_USER_PASSWORD`.
  It is created on first start and its password re-applied on every start, so changing
  the variable and restarting changes the password. Links created before accounts
  existed are given to the admin. With no password set, a random one is generated and
  logged, so there is never a known default.
- **Sign-up:** open by default. Set `APP_ACCOUNTS_INVITE_CODE` to require a code you
  hand out, or `APP_ACCOUNTS_SIGNUP_ENABLED=false` to close it (existing accounts keep
  working). Usernames are 3-32 characters (letters, digits, `.`, `-`, `_`, stored
  lower-case); passwords are 10-72 characters, stored as BCrypt hashes.
- **Sessions:** the web app signs in through `/api/v1/auth/*` and gets an HttpOnly,
  SameSite=Lax session cookie, plus a 30-day "keep me signed in" cookie when ticked.
  That cookie matters on hosts that sleep or restart the app: sessions live in memory,
  and it signs people straight back in. It is signed with `APP_ACCOUNTS_REMEMBER_ME_KEY`
  (any long random string); if unset, a key is derived from the admin password, so
  changing that password signs everyone out. Changing an account's password ends its
  remembered sign-ins. Sign out with `POST /api/v1/auth/logout`.
- **CSRF:** cookie-authenticated requests that change data must echo the readable
  `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header (the web app does this).
- **Scripts and the API:** HTTP Basic still works on every request
  (`curl -u name:password ...`). Those requests carry no cookies, so they need no CSRF
  token. 401 responses carry no `WWW-Authenticate` challenge, so browsers never show
  their own password pop-up.
- **Brute force:** after 10 failed sign-ins for one username from one address (or 50
  from one address) in 15 minutes, that address must wait; at most
  `APP_ACCOUNTS_SIGNUPS_PER_HOUR` (default 10) new accounts per address per hour. Counts
  are in memory, per instance.
- **Rate limiting** is per client IP. Behind a proxy or PaaS, the IP comes from
  `X-Forwarded-For` only when the request arrives from a trusted internal proxy
  (`server.forward-headers-strategy: native`); the raw header is never trusted.
  `X-API-Key` gives a separate bucket only for keys listed in
  `APP_RATELIMIT_API_KEYS`; other keys are ignored.
- **Prometheus** scrapes with the admin login: copy
  `monitoring/scrape-password.example` to `monitoring/scrape-password` (git-ignored)
  and put the admin password in it.
- Always serve over HTTPS in production (cookies are marked Secure automatically there).

## Observability

- Metrics: `GET /actuator/prometheus` (includes `http_server_requests_*` with
  percentile histograms and custom `urlshortener_cache_*` counters).
- Grafana: http://localhost:3000 → dashboard **URL Shortener** (request rate,
  redirect p50/p95/p99, cache hit/miss, cache hit ratio).

## Deployment

A multi-stage [`Dockerfile`](Dockerfile) produces a small runtime image:

```bash
docker build -t url-shortener .
docker run -p 8080:8080 --env-file .env url-shortener
```

An example [`fly.toml`](fly.toml) shows a Fly.io deployment using managed
Postgres/Redis/Kafka via secrets. Add your live demo URL here once deployed.

### Full stack on Aiven's free tier

Two profile groups run the complete design (Postgres, Valkey as the Redis L2 cache
and rate limiter, and Kafka for click analytics) on Aiven's free services. They
differ only in how the app logs in to Kafka:

| `SPRING_PROFILES_ACTIVE` | Kafka login | Extra variables |
|---|---|---|
| `aiven` | client certificate (mutual TLS) | `KAFKA_ACCESS_CERT`, `KAFKA_ACCESS_KEY` |
| `aiven-sasl` | username + password (SASL over TLS) | `KAFKA_USERNAME`, `KAFKA_PASSWORD`, optional `KAFKA_SASL_MECHANISM` (default `SCRAM-SHA-256`) |

Shared settings live in [`application-aiven-base.yml`](src/main/resources/application-aiven-base.yml);
the login settings in `application-aiven-kafka-cert.yml` and `application-aiven-kafka-sasl.yml`.

1. In the Aiven console create free **PostgreSQL**, **Valkey** and **Kafka** services
   in the same region as your app host. In PostgreSQL's *Databases* tab add `urlshortener`.
2. In the Kafka service's *Topics* tab create `click-events` with **2 partitions**
   (the free-tier maximum). The app also creates it on startup if it is missing.
3. In the Kafka service's connection information pick the login method. Both need the
   **CA certificate**. Certificate login also needs the access certificate and key;
   SASL shows its own port, user and password. Use the matching port in
   `KAFKA_BOOTSTRAP_SERVERS`.
4. Deploy the Docker image (e.g. a Render web service) with the profile from the table
   and the variables listed at the top of `application-aiven-base.yml`. PEM values
   (certificates, key) are pasted in whole, as multi-line values.
5. On a 512 MB host, add `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k`.

Flyway creates the schema on first start. Check that `/actuator/health` shows `db`
and `redis` as `UP`, then open a short link and confirm the click appears in
`/api/v1/stats/{code}` (that path goes through Kafka).

## Project layout

- `codec/` - Base62 encode/decode
- `idgen/` - `IdGenerator` strategies (DB sequence, KGS)
- `cache/` - hand-rolled `LruCache` + two-tier `UrlCacheService`
- `alias/` - Bloom filter for custom-alias existence checks
- `ratelimit/` - Redis Lua token-bucket limiter + servlet filter
- `analytics/` - Kafka producer/consumer for click events (classified into `click_event` rows)
- `qr/` - SVG QR rendering (ZXing core)
- `sharding/` - `ConsistentHashRing` + `ShardRouter`
- `controller/`, `service/`, `repository/`, `domain/`, `dto/`, `config/`
