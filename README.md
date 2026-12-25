# ProjectM 
[![CI](https://github.com/OverSkam/MCDaedalus/actions/workflows/ci.yml/badge.svg)](https://github.com/OverSkam/MCDaedalus/actions/workflows/ci.yml)

Build Minecraft plugins from visual blocks. Users assemble logic on a canvas, the backend
compiles it into a ready-to-drop JAR.

This repository is the backend: a Spring Boot multi-module reactor with an HTTP API and a
separate compile worker. The web client lives in its own repository.

**Live at [www.mcdaedalus.com](https://www.mcdaedalus.com)**, API at `https://api.mcdaedalus.com`.
Registration sends a real verification email, so sign up with an address you can read; from an
empty account to a downloaded JAR takes about a minute.

---

## Architecture

Three modules under a parent POM:

| Module | Role |
|---|---|
| `projectm-common` | What both apps share: message DTOs, queue topology, entities and the Liquibase migrations |
| `projectm-api` | REST API: authentication, project CRUD, queueing builds, build status |
| `projectm-build-worker` | RabbitMQ consumer: compiles plugins, uploads artifacts, cleans up after deletions |

Storage is split by what each store is good at:

| Store | Owns |
|---|---|
| PostgreSQL | `users`, `verification_tokens`, `user_sessions`, `plugin_builds`, `outbox_messages` — anything relational or transactional |
| MongoDB | Projects and their visual document (`projectData`), which is deeply nested and schemaless; snapshots of projects that are being built |
| Redis | `tokenVersion` cache, so JWT validation does not hit Postgres on every request; rate limit counters |
| Object storage (S3 API) | Compiled JAR artifacts — S3Mock in development, Cloudflare R2 in production |
| RabbitMQ | Compile, cleanup and mail queues, each with a dead-letter exchange |

### Compile flow

```
POST /compile
   └─ row in plugin_builds (QUEUED) and a message in the outbox, in one transaction
        └─ outbox relay publishes the CompileTaskMessage and waits for the broker's confirm
             └─ worker atomically claims the build (QUEUED → RUNNING)
                  └─ loads the snapshot of the project from Mongo, validates and compiles it in a child JVM
                       └─ uploads the JAR to object storage
                            └─ status SUCCESS (or FAILED with the reason)
```

The API never compiles anything and the worker never serves HTTP. They share only the
`projectm-common` module and the two databases.

---

## Tech stack

Spring Boot 4.1 · Java 21 · Spring Security 7 · Hibernate 7 · Jackson 3 · Liquibase ·
AWS SDK v2 · springdoc-openapi · Lombok.

Plugin compilation itself is delegated to `visual-core`, an external library that owns the
visual element model, its validation rules and the Java code generator.

---

## Prerequisites

- **JDK 21** — a JDK, not a JRE. The worker invokes the Java compiler at runtime, so
  `ToolProvider.getSystemJavaCompiler()` must return something.
- **Docker** with Compose, for the infrastructure and the applications.
- **A GitHub token with `read:packages`.** `visual-core` is published to GitHub Packages,
  which requires authentication **even though the package is public**. Without this the
  build cannot resolve its dependencies. This trips up every fresh clone.

Put the token in `~/.m2/settings.xml`:

```xml
<settings>
  <servers>
    <server>
      <id>github</id>
      <username>YOUR_GITHUB_USERNAME</username>
      <password>YOUR_TOKEN_WITH_read:packages</password>
    </server>
  </servers>
</settings>
```

The `github` id must match the repository id in the root `pom.xml`.

---

## Getting started

**1. Create a `.env` file in the repository root**

```properties
JWT_TOKEN_SECRET=<see below>
MAILTRAP_USERNAME=<your mailtrap inbox username>
MAILTRAP_PASSWORD=<your mailtrap inbox password>
```

The JWT secret is required and has no default — the application will not start without it.
It is Base64URL-decoded and used as an HMAC-SHA key, so it needs at least 32 decoded bytes:

```bash
openssl rand -base64 32 | tr '+/' '-_' | tr -d '='
```

Registration and password reset send real email through SMTP. The `local` profile points at
[Mailtrap](https://mailtrap.io), which captures messages instead of delivering them.

Both emails link to the **web client**, not to the API, because completing a password reset
requires a form. The client reads the `token` query parameter and calls the API itself:
`/verify` calls `GET /api/v1/auth/verify`, and `/reset-password` posts the token together
with the new password. Point `APP_VERIFICATION_URL` and `APP_PASSWORD_RESET_URL` at wherever
the client is served.

**2. Build the application jars**

```bash
./mvnw clean package -DskipTests
```

Keep the `clean`: files that moved between modules otherwise stay in `target` and end up in the jar
twice.

The images copy these jars in rather than building inside Docker, which keeps the GitHub
Packages token out of the image build.

**3. Start everything**

```bash
docker compose up --build
```

This starts PostgreSQL, MongoDB, Redis, RabbitMQ and S3Mock with the artifact bucket, then
the API, and finally the worker once the API reports healthy — the API owns the Liquibase
migrations and the worker only validates the schema.

The API listens on `:8080`. Interactive API docs are at
http://localhost:8080/swagger-ui.html, and the health endpoint is at
http://localhost:8080/actuator/health.

Stop with `docker compose down`, or `docker compose down -v` to also wipe the data.

### Running from the IDE instead

Start only the infrastructure, then run the two applications yourself:

```bash
docker compose up -d postgres mongo redis rabbitmq s3mock
./mvnw install -DskipTests
./mvnw -pl projectm-api spring-boot:run
./mvnw -pl projectm-build-worker spring-boot:run
```

`projectm-api` and `projectm-build-worker` both depend on `projectm-common`, which Maven
resolves from the local repository, so `install` has to happen first. Note the absence of
`-am`: adding it makes Maven run the goal against `projectm-parent`, a POM-packaged aggregator
with no application class, and the run fails with `NoClassDefFoundError: SpringApplication`.

### Tests

```bash
./mvnw clean verify
```

They need Docker. `test` runs the tests of each module against real databases in containers. `verify`
also builds the images of both applications and walks the whole way of a user: register, follow the link
in the email, save a project, build it, download the JAR.

---

## Configuration

Every setting has a working local default except the JWT secret. Override through
environment variables or `.env`.

| Variable | Default | Purpose |
|---|---|---|
| `JWT_TOKEN_SECRET` | *(none — required)* | HMAC key for signing tokens |
| `JWT_ACCESS_TTL` / `JWT_REFRESH_TTL` | `7d` / `30d` | Token lifetimes. Lower the first to `15m` once the client uses `/auth/refresh` |
| `LIMIT_PROJECTS_PER_USER` / `LIMIT_PROJECT_SIZE` | `50` / `2MB` | Quotas on projects |
| `RATE_LIMIT_BUILDS_PER_USER` | `100` | Builds per user per hour |
| `RATE_LIMIT_LOGIN_PER_ACCOUNT` / `RATE_LIMIT_LOGIN_PER_IP` | `10` / `100` | Login attempts per 15 minutes |
| `RATE_LIMIT_REGISTER_PER_IP` | `10` | Registrations per hour |
| `RATE_LIMIT_MAIL_PER_EMAIL` / `RATE_LIMIT_MAIL_PER_IP` | `3` per 15 min / `20` per hour | Verification and reset emails |
| `OUTBOX_POLL_INTERVAL` | `1s` | How often stored messages are sent to RabbitMQ |
| `COMPILER_TIMEOUT` / `COMPILER_MAX_HEAP_MB` | `2m` / `384` | Limits of one compilation (worker) |
| `ARTIFACT_RETENTION` | `30d` | Age at which JARs are deleted; the newest JAR of every project stays (worker) |
| `WORKER_MEMORY` / `WORKER_CPUS` | `1280m` / `1` | Container limits of the worker, read by compose |
| `SPRING_PROFILES_ACTIVE` | `local` | `local` uses Mailtrap, `prod` uses Resend |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `localhost:5432` / `postgres` / `1` | PostgreSQL |
| `MONGODB_URI` | `mongodb://projectm:projectm@localhost:27017/projectm?authSource=admin` | MongoDB |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` / `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `localhost` / `5672` / `projectm` / `projectm` | RabbitMQ |
| `S3_ENDPOINT` / `S3_BUCKET` / `S3_ACCESS_KEY` / `S3_SECRET_KEY` | `http://localhost:9000` / `projectm-artifacts` / `projectm` / `projectm123` | Artifact storage (worker) |
| `S3_PUBLIC_ENDPOINT` / `S3_REGION` / `S3_LINK_TTL_MINUTES` | `http://localhost:9000` / `us-east-1` / `10` | Artifact storage (API) — the public endpoint must be the address the *browser* resolves, since it ends up inside the signed download link |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Allowed browser origins |
| `APP_VERIFICATION_URL` | `http://localhost:5173/verify` | Frontend page the verification email links to |
| `APP_PASSWORD_RESET_URL` | `http://localhost:5173/reset-password` | Frontend page the password reset email links to |
| `APP_MAIL_FROM` | `no-reply@projectm.local` | Sender address on outgoing mail |
| `MAILTRAP_USERNAME` / `MAILTRAP_PASSWORD` | *(none)* | SMTP credentials on the `local` profile |
| `RESEND_API_KEY` | *(none)* | SMTP credentials on the `prod` profile |

The credentials in `docker-compose.yaml` are local development defaults and are meant to be
overridden everywhere else.

### Local infrastructure

| Service | Port | Credentials |
|---|---|---|
| PostgreSQL | 5432 | `postgres` / `1`, database `postgres` |
| MongoDB | 27017 | `projectm` / `projectm` |
| Redis | 6379 | — |
| RabbitMQ | 5672, UI on 15672 | `projectm` / `projectm` |
| S3Mock | 9000 | any |

The relational schema is owned by Liquibase (`projectm-common/src/main/resources/db/changelog`)
and Hibernate runs with `ddl-auto: validate`, so the schema is never modified by the ORM. The API
runs the migrations, the worker only validates. Mongo has a small counterpart, `MongoMigrations`.

---

## Deployment

The live instance runs this same stack on one Ubuntu VM in Google Cloud, through
`docker-compose.prod.yaml`.

- **The jars are built on the machine** and the images only copy them in, which keeps the
  GitHub Packages token out of every image layer.
- **The production compose file differs in three ways**: no object-storage container, because
  artifacts go to Cloudflare R2; no published database ports; and the API bound to
  `127.0.0.1:8080` rather than to every interface.
- **No inbound port is open at all.** A Cloudflare Tunnel runs as a systemd service and dials
  outward, so `https://api.mcdaedalus.com` terminates TLS at Cloudflare and reaches the API over
  the loopback interface. The VM's public IP answers nothing.
- **R2 speaks the S3 API**, so the same presigner code serves download links in both
  environments — only the endpoint and the region differ.
- **Mail goes through Resend** on the `prod` profile, DKIM-signed for the domain.
- **The web client is a static build on Vercel**, which is why the API has to allow its origin
  through `APP_CORS_ALLOWED_ORIGINS`, and why the email links point at the client rather than at
  the API.

`SPRING_PROFILES_ACTIVE=prod` has to be in `.env`; compose refuses to start without a profile, because
falling back to `local` would send real users' mail to Mailtrap.

### Backups

`scripts/backup.sh` dumps both databases into `./backups` and keeps two weeks of them. Set
`BACKUP_BUCKET` in `.env` to copy every dump to R2 as well; the S3 keys need write access to that
bucket. Nightly, from cron:

```
15 3 * * * cd /path/to/project && ./scripts/backup.sh >> backups/backup.log 2>&1
```

Restoring replaces the current data. Stop the applications first:

```bash
docker compose -f docker-compose.prod.yaml stop api worker
```

```bash
docker compose -f docker-compose.prod.yaml exec -T postgres pg_restore -U postgres -d postgres --clean --if-exists < backups/postgres-<stamp>.dump
```

```bash
docker compose -f docker-compose.prod.yaml exec -T mongo sh -c 'mongorestore -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin --archive --gzip --drop' < backups/mongo-<stamp>.archive.gz
```

Swagger and the OpenAPI document are disabled in production, so the route list below is the
reference.

---

## API

All routes are under `/api/v1`. Everything except the auth endpoints requires a
`Authorization: Bearer <token>` header. Every response — success or failure — is wrapped in
`{ "message": "...", "data": ... }`. Failures also carry a `code`, such as `BUILD_IN_PROGRESS` or
`EMAIL_NOT_VERIFIED` (all of them are in `ErrorCode`). Clients should decide by the code: messages are
written for people and may change.

**Authentication**

```
POST   /auth/register              POST /auth/login
GET    /auth/verify?token=         POST /auth/resend-verification
POST   /auth/forgot-password       POST /auth/reset-password
POST   /auth/refresh               POST /auth/logout
POST   /auth/logout-all
```

`login` and `refresh` return an access `token` and a `refreshToken`. A refresh token works once:
every refresh replaces it. `logout` closes the session of the refresh token it is given.

**Projects**

```
GET    /projects                   list (paged; returns id and name only)
POST   /projects                   create
GET    /projects/{id}              full project including its visual document
PATCH  /projects/{id}/metadata     rename
PATCH  /projects/{id}/data         apply a diff to the visual document
PUT    /projects/{id}/data         replace the visual document
DELETE /projects/{id}
```

A project carries a `revision`. Both data endpoints return the new one and accept
`?revision=` with the one the client started from; if someone saved in between, the answer is 409.
Without the parameter the change is applied to the latest version.

**Builds**

```
GET    /projects/{id}/builds                    paged build history
POST   /projects/{id}/compile                   queue a compile
GET    /projects/{id}/builds/{buildId}          one build
GET    /projects/{id}/builds/{buildId}/artifact temporary signed link to download the JAR
```

A failed validation puts the reports into `errorDetails` as JSON. `errorMessage` repeats them as a
string for older clients.

Requests over a limit get 429 with `Retry-After`. Every response has an `X-Request-Id`, which leads
to the log lines of that request.

---

## Design notes

The parts that are less obvious from reading the code top to bottom.

**Messages go through an outbox.** The compile message is a row written in the same transaction as
the build, and a relay moves it to RabbitMQ, removing the row only after the broker confirms.
Either both exist or neither does, and a broker outage delays builds instead of losing them. The
price is at-least-once delivery, which the consumers tolerate. Deleting a project works the same
way, so its builds and artifacts cannot be orphaned.

**Emails take the same road.** A request only stores the email; a listener in the API talks to the
mail server, with timeouts, retries and a dead-letter queue. A slow mail server therefore delays emails
and nothing else. Sending inside the request would hold a database connection for as long as the mail
server is silent, and a few of those are enough to stop the whole API.

**Builds are claimed atomically.** The worker moves a build `QUEUED → RUNNING` with a
conditional bulk update and checks the affected row count, so two workers cannot take the same one.
Every claim raises an attempt number, and only the latest attempt may finish the build. That makes
it safe to take over a `RUNNING` build when the broker redelivers its message, which it does only
after the previous worker is gone. Because a bulk JPQL update bypasses the auditing listener, the
modification timestamp is set explicitly in the query — otherwise stale builds would be
invisible to the reaper.

**A build compiles what the user saw.** The request copies the project into a snapshot, and the worker
compiles that copy, so an edit made while the build waits does not slip in. The build keeps the
`projectRevision` it was made from, which tells a client whether a finished JAR is still current. The
snapshot is deleted after the build; a TTL index collects the ones left by builds that never finished.

**One active build per project, enforced twice.** There is a check in application code, for
a comprehensible error message, and a partial unique index over `QUEUED`/`RUNNING` rows,
because check-then-act is not atomic and two concurrent requests would otherwise both pass.

**Failures are classified before they are handled.** Validation and malformed-source errors
are the user's problem: the build is marked `FAILED` and the message is acknowledged, since
retrying cannot help. Infrastructure errors release the claim back to `QUEUED` and rethrow,
so the retry and dead-letter machinery still works. Without that release, a retry would find
the build already `RUNNING`, quietly return, and acknowledge a message that never did
anything.

**A build does not stay stuck.** When a message runs out of retries it goes to the dead-letter
queue and its build is failed at the same moment, since the partial unique index would otherwise
block the project. A scheduled reaper remains as the last resort for anything that slips through.

**Compilation runs in a separate process.** The worker holds credentials for every store, and the
compiler works on user input, so each compile gets its own JVM with an empty environment, a heap
limit and a timeout. A compile that hangs or runs out of memory fails that build only. An empty
environment alone would not hide the credentials, because on Linux a process can read the environment
of its parent through `/proc`; the worker image closes that by making the `java` binary executable but
not readable, which keeps the worker's process closed to others of the same user. It is defence in
depth rather than a sandbox: the child shares the container's file system and network.

**Old JARs are deleted.** An hourly job removes artifacts older than `ARTIFACT_RETENTION`, except the
newest one of each project. The build stays in the history with an empty `artifactKey`.

**The JAR is handed over as a signed link, not as bytes.** The artifact endpoint answers with
a presigned URL, valid for ten minutes, and the browser fetches the object straight from
storage. Streaming it through the API would occupy a request thread and heap for the length of
the download, and the signature keeps the bucket private without the API proxying traffic it
contributes nothing to. The link has to be opened by the browser itself — a client that sends
it through its own HTTP layer, `Authorization` header and all, gets rejected by the signature.

**Sessions are revoked through a version counter.** Each user row carries a `tokenVersion`
embedded in every issued token and cached in Redis. Logging out everywhere, and resetting a
password, increment it — invalidating every outstanding token without any server-side
per-token store. The increment is computed by the database, and the cache accepts only a higher
version than the one it holds, so a slow reader cannot bring a revoked version back. Entries live ten
minutes, which bounds the damage if Redis is unreachable at the moment of a revocation.

**Refresh tokens rotate.** Only their hashes are stored. An old token showing up again means that
two parties hold the session, so it is closed; a grace period of 30 seconds keeps two browser tabs
that refresh at once from triggering this.

**Answers do not reveal other users.** Registering a taken email looks like any other registration
and the owner is told by mail; an unverified account is reported only after a correct password;
someone else's project is a 404, like a missing one.

---

## Known limitations

Honest state of things rather than a roadmap.

- **Logging out one device does not cancel its access token.** The refresh token dies at once, the
  access token lives until it expires. With the default of seven days that is a long time, so
  `JWT_ACCESS_TTL` should drop to minutes as soon as the client refreshes.
- **Worker concurrency is one.** Compiles no longer share a JVM, so it can be raised, but each one
  takes up to `COMPILER_MAX_HEAP_MB` plus overhead, and `WORKER_MEMORY` has to grow with it.
- **The runtime jar is a binary in git** (`projectm-build-worker/libs`) and has to be updated by hand
  together with `visual-core`, until it is published as a versioned artifact.
- **Builds are not byte-reproducible.** The Spigot API dependency is a snapshot.
- **The AWS SDK is pinned to 2.29.52.** From 2.30 the S3 client sends integrity headers that
  Cloudflare R2 rejects unless checksum calculation is configured down to `WHEN_REQUIRED`.

---

## Repository layout

```
projectm-common/         shared DTOs, entities, queue topology
  src/main/resources/db/changelog/   Liquibase migrations
projectm-api/            REST API
projectm-build-worker/   compile worker
  libs/                  runtime jar bundled into compiled plugins
projectm-e2e/            end-to-end test over the Docker images of both applications
docker-compose.yaml      local infrastructure and both applications
docker-compose.prod.yaml production stack: no object-storage container, no exposed databases
scripts/backup.sh        database backups
```
