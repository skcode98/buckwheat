# Plan — split the family-sync backend out of the Android repo and rewrite it in Node.js

**Status:** phases 0–5 done and verified. phases 6–8 not started (all need external access).
**Progress (2026-10-01):**

| Phase | State | Evidence |
|---|---|---|
| 0 — shared plumbing | done | `gradlew -p server generateSyncContract` writes `.kilo/sync-contract.json`; `SyncContractExportTest` (4 tests) proves it against an independent regex scrape of `SyncStore.kt` |
| 1 — Node scaffold | done | `D:\Just-try\buckwheat-sync`, `git init` done, **no commit yet** (remote name still unresolved — see §8) |
| 2 — domain | done | `domain/merge.js`, `domain/validation.js`, `domain/tables.js`, `config.js`, `middleware/*` — no I/O |
| 3 — persistence | done | `db/pool.js`, `db/migrate.js` (own `schema_migrations` ledger, seeds from `flyway_schema_history`, applies V4 only), `db/syncStore.js`, `db/familyStore.js` |
| 4 — HTTP | done | `routes/{sync,family,health}.js`, `auth/{tokens,bearer}.js`, `app.js`, `index.js` |
| 5 — test parity | done | **181 tests green** (143 ported + 38 new), plus `npm run smoke`: 20/20 checks against the real `npm start` process on a real Postgres |
| 6 — ~~second Supabase project~~ | **dropped** | you chose to use the existing Supabase project instead |
| 7 — new Render service on the same database | **done** | `family-sync-node` live at https://family-sync-node.onrender.com, Node runtime, singapore, same `DATABASE_URL` as the Kotlin service |
| 8 — Android + repo cleanup | **not started** | deliberately held until the rollback window in §8 closes |

**Deployed 2026-10-01.** The new service is live and verified end to end:

- `GET /health` → `{"status":"ok"}`
- **39/39** on the 38-check live probe (it grew to 39; see below), and the **Kotlin service scores the
  same 39/39 against the same probe**, so the two are indistinguishable over the wire.
- **A token minted by the Kotlin service authenticates against the Node service**, resolving to the
  same member and family. That is what lets an enrolled family move to the new base URL without being
  signed out.
- Migration state on the live database: `flyway_schema_history` intact at V1–V4, `schema_migrations`
  at V1–V4, both V4 indexes present, RLS on all 14 family tables and off only on the two migration
  ledgers.
- Production cleaned: 10 synthetic families from earlier probe runs deleted, the real `Suraj`/`Peru`
  family untouched.

Two findings worth carrying forward:

1. **The live database is Supabase project `gedztjykdloyacuxopat` (ap-southeast-1), not the one
   `SUPABASE_ACCESS_TOKEN` grants access to** (`riwrrullfheclskqqing`, ap-northeast-1, which is a
   different project that happens to hold a copy of the family-sync tables). Anything that inspects
   production has to go through the Render service's own credentials; the Supabase token is useless
   for it and querying it would have been reading the wrong database.
2. **The probe's pagination section was broken, not the service.** It passed `$bulk[$page]` as
   `changes`, which is one change object rather than an array of them, and both services answered
   `changes_invalid`. Fixed to push in one request (the cap is 1000) and page the pull, asserting
   every bulk id arrives exactly once across the page boundary. That is where the 39th check came
   from.

**Change of plan (2026-10-01): reuse the existing Supabase project.** No second project. A new Render
service — `family-sync-node`, because the Kotlin service already owns the name `family-sync` in the
same account — points at the same `DATABASE_URL`. Two consequences, both handled:

- Token hashes are SHA-256 hex on both sides, so an already-enrolled family works against either base
  URL with no re-enrolment. That is what makes the cutover cheap.
- Both migrators must be able to boot from one schema. `npm run check:shared-database` proves it
  against both real services on a real Postgres: **20/20 checks green**, including
  `flyway_schema_history` coming out untouched row for row, the Kotlin service booting again afterwards
  with V4 a no-op, and a token minted by Kotlin authenticating against Node.

Also done: `contract/sync-contract.json` copied to `app/src/test/resources/`, and the Kotlin side is
untouched otherwise — `:app` behaviour is unchanged and `:server:test` is still 147/147 green
(143 original + 4 new). The Kotlin service remains deployable as-is, which is what makes the rollback
target in §8 real.

Two things the plan got wrong, resolved in the implementation and worth remembering:

1. §5 said to keep `pg_advisory_xact_lock(hashtext(...))` per-family sync serialisation. **The Kotlin
   service has no advisory locks** — only `set lock_timeout = '4s'` with SQLSTATE `55P03` mapped to
   `409 sync_lock_timeout`. The Node port matches the code, not the plan. (An advisory lock *is* used
   around migrations, which is what Flyway did.)
2. §4 said to use `node-pg-migrate`. A ~60-line runner instead, because adoption has to seed its own
   ledger from `flyway_schema_history` and leave that table untouched.

**Decisions taken (confirmed with you):**
1. The Node backend lives in a **new sibling git repository**, not a subfolder of this one.
2. Verification is **port the full test suite first, then parallel-run both servers** and diff
   responses before cutover.
3. **The same Supabase project is reused**, not a second one. The Kotlin service keeps running against
   it as the rollback target; both can write the same families at once.

**Target:** `D:\Just-try\buckwheat-sync` (new repo), deployed to Render as a native Node service
(no Docker), same Supabase database, same Android app, unchanged for the user.

---

## 1. Why this is worth doing

The current split is only half-done. `server/` is a separate Gradle build, which keeps the Kotlin
backend out of the Android compile — but it is still tracked in the Android repository, carries its
own toolchain, and needs a multi-stage `Dockerfile` purely to dodge the root `build.gradle.kts`
Android plugins. Removing Docker removes the only reason the backend could not be a plain native
build, so the rewrite and the cleanup are the same project.

---

## 2. Verified current state

### 2.1 What exists

| Area | Detail |
|---|---|
| Tracked under `server/` | **37 files** — 17 Kotlin main, 11 Kotlin test, 4 SQL migrations, `logback.xml`, `build.gradle.kts`, `settings.gradle.kts`, `Dockerfile` |
| Kotlin test suite | **143 tests**, green as of the last run (`.\gradlew.bat -p server build`) |
| Untracked junk in `server/` | `sv-1.log`, `sv-2.log`, `hs_err_pid3500.log`, `replay_pid3500.log`, `.gradle/`, `.kotlin/`, `build/` |
| HTTP routes | `GET /health`; `POST /v1/sync`; under `/v1/family`: `POST /create`, `/invite`, `/join`, `/leave`, `/whoami`, `/members` and `GET /members` |
| Deployment | `render.yaml` (Docker), `server/Dockerfile`, `.dockerignore`, `DEPLOY.md`, `deploy/` (5 files) |
| CI | **none** — no `.github/` workflows exist, so nothing to unpick |

### 2.2 The one hard coupling — this breaks the Android build if missed

`app/src/test/java/com/danilkinkin/buckwheat/sync/SyncPayloadContractTest.kt:154` reads the
**Kotlin server source file** out of the filesystem and parses it with regexes:

```kotlin
const val SERVER_SPEC_PATH = "server/src/main/kotlin/family/sync/sync/SyncStore.kt"
val SPEC_START = "val ALL: List<TableSpec>"
```

`serverSpecFile()` walks up from `user.dir` looking for that path and throws
`AssertionError("$SERVER_SPEC_PATH not found in any parent of $start")` if it is absent.

**Deleting `server/` without replacing this test fails `:app:testDebugUnitTest`.** Replacing it is
Phase 1 task 4, not an afterthought.

### 2.3 Live database state (verified against production)

- Schema present, Flyway history present, **V1–V3 applied**.
- **V4 (`index_saved_names_by_family`) is NOT applied.** The deploy carrying V4 failed at database
  connect, so it never ran. The Node service must apply it.
- Several throwaway test families exist from the live probe and are safe to truncate.

### 2.4 Environment facts that constrain the design

- Supabase **session-mode pooler, port 5432**. The transaction pooler on 6543 cannot run Flyway or
  a session pool and is now rejected at startup with an explicit message.
- Render free tier sleeps after 15 min idle; first request takes ~30–60 s. Expected, not a fault.

---

## 3. The three invariants that must survive the rewrite

These are where a rewrite silently breaks a shipped app. Each is stated with the evidence that
proves it, so the port can be checked against it rather than against memory.

### 3.1 Wire format is byte-identical

Observed live response to `POST /v1/sync` (abridged, real capture):

```json
{
  "cursor": 13,
  "hasMore": false,
  "accepted": [{ "table": "transactions", "id": "36bd7006-689c-457e-bf0c-c480cccfffc8" }],
  "records": [{
    "table": "transactions",
    "id": "36bd7006-689c-457e-bf0c-c480cccfffc8",
    "seq": 13,
    "updatedAt": 1790851156427,
    "version": 2,
    "payload": { "type": "SPENT", "value": "12.50", "spentAt": "1750000000000",
                 "comment": "alice-spend", "category": null },
    "memberId": "8254b69a-4d52-4330-9ed4-97398fd33b41"
  }],
  "conflicts": []
}
```

Hard rules, all of which the Android client depends on:

| Rule | Detail |
|---|---|
| `accepted` entries | objects with exactly `table` and `id`. Never bare UUID strings. |
| `conflicts` entries | `{table, id, reason, wonByMemberId?}` — `wonByMemberId` is **omitted**, never `null`. |
| `reason` values | `stale_version` \| `deleted_remotely` \| `cross_family_write` |
| `deletedAt` | omitted when null |
| `hasMore` | always present, boolean. Client loops on it. |
| error body | `{"error": "<code>"}` for every failure |

### 3.2 Payload value coercion — the easiest thing to get wrong

Look again at the `payload` object above:

```json
"value": "12.50", "spentAt": "1750000000000"
```

**Numbers are JSON *strings* inside `payload`.** This is not accidental: the Kotlin server reads
every non-boolean column with `rows.getString(...)` and emits it via `JsonPrimitive(...)`. The
Android client then parses with `requireString("value")` and `requireLong("spentAt")` —
`getLong` coerces the string, so it works.

In Node with `pg` this does **not** happen by default, and it is the single most likely source of a
silent migration bug:

- `numeric` (`value`, `budget`, `totalSpent`, `amount`, `target_amount`, `current_amount`) — `pg`
  already returns these as strings. Keep them strings.
- `bigint` (`spent_at`, `start_date`, `finish_date`, `actual_finish_date`, `deadline`, `created_at`)
  — `pg` returns `int8` as a string too. **Keep it a string.**
- `integer` (`day_of_month`, and `version` where it appears as a payload column) — `pg` returns
  `int4` as a **number**. Kotlin emitted it as a string. **Coerce to string**, or the bytes differ
  and the Phase 6 equivalence check will catch it.
- `boolean` (`enabled`, `is_imported`, `completed`) — must stay a real JSON boolean. The Kotlin
  server special-cased exactly this.
- nullable columns — must be JSON `null`, not the string `"null"`. (Same class of bug as the
  Android `optString(key, null)` defect found earlier.)

Note the **envelope** and the **payload** use different rules and both must be preserved:
`seq` / `updatedAt` / `version` at record level are JSON **numbers**; the same concepts *inside* a
payload are strings. A single "convert everything" helper will break one of them.

### 3.3 Existing device tokens must keep working

Tokens are stored as `sha256(token)` hex in `member_tokens.token_hash`. SHA-256 is
language-independent, so `crypto.createHash('sha256').update(token, 'utf8').digest('hex')` produces
identical hashes and **no user has to re-authenticate**. Cheap to get right, expensive to get wrong;
Phase 5 includes an explicit cross-check against a hash read from the live database.

---

## 4. Phase plan

Each phase ends with a stated gate. Do not start a phase until the previous gate is green.

### Phase 0 — Freeze and capture the contract (no behaviour change)

Nothing is deleted or rewritten yet. This phase exists so later phases have something exact to port
*to*.

1. Tag the current commit so the Kotlin service stays deployable as the rollback target.
2. **Generate `sync-contract.json`** from the Kotlin server rather than hand-transcribing it. Add a
   throwaway Gradle task or JUnit test in `server/` that serialises `SyncTables.ALL` (table name,
   ordered payload keys, SQL column, SQL type cast, nullable, `hasMember`) to JSON, plus the list
   of error codes and the response field names.
3. Commit the generated file to the new backend repo as `contract/sync-contract.json`.
4. Copy it into the Android repo at `app/src/test/resources/sync-contract.json`.

*Gate:* the generated file round-trips and matches what `SyncPayloadContractTest` extracts today.
Compare them programmatically — that comparison is the proof.

**Why generate rather than transcribe:** the payload key lists are the highest-risk hand-copied data
in this migration, and a single wrong key corrupts data silently.

### Phase 1 — Create the sibling repo

```
D:\Just-try\buckwheat-sync\
  package.json            node >= 20, type: module, engines declared for Render
  render.yaml             native Node service, no Dockerfile
  src/
    config.js             env parsing (port-6543 guard, required password, redactedTarget)
    app.js                HTTP server + middleware wiring
    routes/health.js
    routes/family.js
    routes/sync.js
    domain/tables.js      <- generated from contract/sync-contract.json
    domain/validation.js  PayloadColumn checks, type allow-list, numeric/text bounds
    domain/merge.js       pure LWW + tombstone rules  (port of PushMerge.kt)
    db/pool.js            pg Pool, retry/backoff, redacted diagnostics
    db/migrate.js         migration runner + adoption
    db/syncStore.js       push/pull, readWindow, write
    db/familyStore.js     families, invites, members, leave
    auth/tokens.js        sha256 mint/verify/revoke
    middleware/rateLimit.js
    middleware/bodyLimit.js
    middleware/errors.js
  migrations/             V1..V4 copied verbatim
  contract/sync-contract.json
  test/
  README.md, DEPLOY.md, OPERATIONS.md   (moved from this repo)
```

Dependencies, chosen deliberately:

| Need | Choice | Reason |
|---|---|---|
| HTTP | `express@5` | boring, Render-native, first-class `req.ip` for rate limiting |
| Postgres | `pg` | returns numerics as strings, matching invariant 3.2 |
| Migrations | `node-pg-migrate` or a thin custom runner | see Phase 3 |
| Tests | `vitest` | fast; one tool for unit + integration |
| Embedded PG (tests) | `embedded-postgres` | downloads a real PG binary; **no Docker required** |
| Logging | `pino` | structured, Render-friendly |

*Gate:* `npm ci && npm test` runs (0 tests ok) and the service boots locally against nothing,
printing `connecting to <host>:<port> as <user>`.

### Phase 2 — Pure domain logic

Port with **no** I/O so it is directly unit-testable:

- `merge.js` ← `PushMerge.kt`: accept if `incoming.version >= stored.version`, else reject;
  tombstone accept; cross-family → `cross_family_write`; version = `max(stored, incoming) + 1`.
- `validation.js` ← `PayloadValidation.kt` + `requireValidValue`: text length cap, numeric
  integer-digit/scale bounds, `type` allow-list, UUID validity for `period_id`, `NaN`/`Infinity`
  rejection.
- Tombstone rules: **skip validation entirely when `deletedAt != null`**, and skip the write when
  the row does not exist (accepted, nothing written). This is the fix for the `payload_incomplete`
  400-wedge and for the `period_id` uuid FK failure. Both are easy to regress.

*Gate:* every case in `PushMergeTest` passes in Node.

### Phase 3 — Persistence and migrations

Keep these SQL semantics identical — they are load-bearing:

- one **global** `sync_sequence` shared by all seven tables
- `insert ... on conflict (id) do update set ... where <table>.family_id = excluded.family_id`
  (that `where` clause is what turns a cross-family collision into 0 rows, which is then demoted to
  a per-record conflict rather than a 403)
- `pg_advisory_xact_lock(hashtext(...))` to serialise per-family sync
- `pg_try_advisory_xact_lock` → `conflict` / `sync_lock_timeout`
- RLS enabled with no policies (`V3`) — untouched; `postgres` bypasses RLS and that stays documented

**Migration strategy.** Do not re-run V1–V3 against production. Instead:

1. Read `flyway_schema_history`; if it exists, seed the Node runner's bookkeeping from the applied
   versions so V1–V3 are considered done.
2. Apply **V4 only**.
3. Keep the same `V*.sql` files verbatim so the Kotlin service could still run against the database
   during the parallel phase.

*Gate:* against a copy of production, the runner reports V1–V3 applied, applies V4, and leaves
`flyway_schema_history` intact.

### Phase 4 — HTTP layer

Port routes, auth, rate limiting, and body limits with **identical status codes and error strings**:

`unauthenticated`, `payload_incomplete`, `payload_invalid`, `changes_invalid`, `code_required`,
`invite_not_found`, `invite_already_used`, `invite_expired`, `displayName_required`,
`displayName_too_long`, `code_too_long`, `too_many_invites`, `rate_limited`, `payload_too_large`,
`conflict`, `not_found`, `internal_error`, `sync_lock_timeout`.

*Gate:* the 38-check live probe script (currently at `%TEMP%\opencode\sync-e2e.ps1`) passes 38/38
against a locally running Node server.

### Phase 5 — Test parity

Port all 143 tests:

| Kotlin | Node target |
|---|---|
| `PushMergeTest` (pure) | `test/merge.test.js` |
| `ConfigTest` (pure) | `test/config.test.js` |
| `SyncRouteTest` | `test/sync.routes.test.js` |
| `FamilyScopeTest` | `test/family.scope.test.js` |
| `FamilyBodyTest` | `test/family.body.test.js` |
| `InviteRedeemTest` | `test/invite.test.js` |
| `HealthRoutesTest` | `test/health.test.js` |
| `SchemaMigrationTest` | `test/migrations.test.js` |

Plus two that did not exist and should:

1. **Token-hash parity** — read a real `token_hash` from production and assert `sha256(token)`
   matches. Proves no re-auth is required.
2. **Payload coercion** — assert `spentAt` and `value` serialise as JSON strings and `enabled` as a
   JSON boolean. Locks invariant 3.2.

*Gate:* 145 tests green in Node.

### Phase 6 — Response equivalence between the two implementations

1. Boot **both real services** against one local Postgres and drive an identical scripted scenario at
   each, **diffing the response bodies**, normalising only `seq`, `cursor`, `updatedAt`, `version` and
   UUIDs.
2. Require zero unexplained differences.
3. Re-run after any change to either implementation.

This is the step that catches invariant 3.2 drift. Unit tests will not: both implementations can be
individually "correct" while disagreeing on whether `spentAt` is `"1750000000000"` or
`1750000000000`, and only the shipped Android client cares.

*Status:* the cross-service half is done and green — `npm run check:shared-database` runs both
services on one database and asserts cross-reading, token portability and shared-sequence ordering
(20/20). The byte-for-byte diff against a **live Render deployment** still has to happen, because it
needs the deployed URL; `DEPLOY.md` §4 step 5 is the manual form of it.

*Gate:* diff empty except for normalised fields.

### Phase 7 — Cutover

1. Push the sibling repo, then create a **new Render service** from `render.yaml` — named
   `family-sync-node`, because `family-sync` is taken by the Kotlin service — pointing at the
   **existing** Supabase project. No second project; the `DATABASE_URL` and `DATABASE_PASSWORD` are
   the ones the Kotlin service already uses.
2. Confirm from the new service that the same token resolves against the old one
   (`DEPLOY.md` §4 step 5). This is the check that proves they really share a database.
3. Point one test device at the new base URL. It must sync without re-authenticating (token parity)
   and must show the family's existing data (pull parity).
4. Re-run the 38-check probe against the new deployment. Require 38/38.
5. Leave the Kotlin service running as the rollback target. Delete it only after the rollback window
   closes — `OPERATIONS.md` § *Retiring the Kotlin service*.
6. Only then start Phase 8.

### Phase 8 — Clean up this repository

Do this **last**, after Phase 7 succeeds.

**Delete outright:**

- `server/` — entire directory: all 37 tracked files plus `sv-1.log`, `sv-2.log`,
  `hs_err_pid3500.log`, `replay_pid3500.log`, `.gradle/`, `.kotlin/`, `build/`
- `.dockerignore`
- `render.yaml` — Render blueprint belongs with the backend repo
- `DEPLOY.md` — superseded by the backend repo's version
- `deploy/` — all 5 files move to the backend repo
- `shot-01-hero.png` — untracked, referenced by nothing; confirm before deleting

**Edit:**

- `.gitignore` — drop the now-dead `/server/build/` entry
- `app/src/test/java/com/danilkinkin/buckwheat/sync/SyncPayloadContractTest.kt` — **replace the
  filesystem+regex parse of `SyncStore.kt` with a read of
  `app/src/test/resources/sync-contract.json`.** Keep both existing test methods and their intent
  (key parity, table-set parity); change only the source of truth.
- `docs/superpowers/specs/2026-09-26-family-sync-design.md` — add a one-line banner: superseded,
  backend is now Node in a separate repo. Keep the document; it is the design record.
- `docs/superpowers/plans/2026-09-26-family-sync.md` — same banner.

**Keep, unchanged:** `.track/` (unrelated agent memory), `README.md`, `POLICY.md`, `AGENTS.md`,
`issue.md`, `AUDIT.md`, `LESSONS.md`, `crowdin.yml`.

**Do not touch `app/**` apart from the contract test** — the Android app is a pure HTTP client and
needs no code change beyond that test.

*Gate:* `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest` green, and `git ls-files server`
returns nothing.

---

## 5. `render.yaml` without Docker

The Docker indirection existed only because the root `build.gradle.kts` applies Android plugins. A
Node service in its own repo has no such problem, so the blueprint gets simpler:

```yaml
services:
  - type: web
    name: buckwheat-family-sync
    runtime: node
    plan: free
    buildCommand: npm ci
    startCommand: npm start
    healthCheckPath: /health
    autoDeployTrigger: commit
    envVars:
      - key: DATABASE_URL        # session pooler, port 5432, postgres.<project-ref> user
      - key: DATABASE_PASSWORD
        sync: false
      - key: TOKEN_LIFETIME_DAYS
        value: "90"
```

No `dockerfilePath`, no `dockerContext`, no `.dockerignore`. Node version comes from `engines` in
`package.json`.

---

## 6. Risks

| Risk | Severity | Mitigation |
|---|---|---|
| Numeric/string coercion drift in `payload` | **critical** | Invariant 3.2; dedicated test on real response bytes; Phase 6 diff |
| Contract test loses its source of truth | **high** | Phase 1 task 4 replaces it before `server/` is deleted |
| V4 never applied in production | medium | Phase 3 applies it explicitly; `check:shared-database` proves `flyway_schema_history` is left intact |
| Push batching reordering breaks the `period_id` FK | medium | Preserve `queued_at` ordering; do not parallelise per-change writes |
| Node pool exhausts Supabase free tier | medium | Cap at 5, matching the current `MAX_POOL_SIZE`. Two services now share the project, so the total is 10 — lower it, never raise it |
| Two migrators racing on one schema | low | V4 is `create index if not exists`; deploy one service, then the other. Verified by `check:shared-database` |
| Re-auth forced on every device | medium | Invariant 3.3 + token-hash parity test |
| Render cold start vs. token TTL | low | 60 s connect retry already added; keep pool `keepAlive` low |
| Losing the rollback path | low | Tag before Phase 0; keep Kotlin service deployed one week |

---

## 7. Definition of done

- [ ] New sibling repo builds, tests, and deploys with no Docker
- [ ] 145 Node tests green (143 ported + 2 new)
- [ ] Parallel-run response diff clean
- [ ] 38/38 on the live probe against the Node deployment
- [ ] A real device syncs against the Node service **without re-authenticating**
- [ ] `git ls-files server` empty; `.dockerignore` and `render.yaml` gone from this repo
- [ ] `:app:assembleDebug :app:testDebugUnitTest` green on this repo after cleanup

---

## 8. Before I start

Two things I still need:

1. **Name and remote for the new repo** — I can scaffold locally at `D:\Just-try\buckwheat-sync`,
   but I cannot create the GitHub remote or push without you.
2. **Confirm `shot-01-hero.png` may be deleted** — untracked, referenced by nothing, but it is your
   file.

One operational note that is easy to miss: the Supabase password was pasted in plaintext earlier in
this session. Rotate it before cutover and update the Render env var in the same sitting — a rotated
password that Render does not have looks exactly like the `Broken pipe` deploy failure just fixed.
