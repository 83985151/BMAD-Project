# Story 1.4 review-fix verification (2026-11-10)

## Actually executed and passed

- Frontend: `npm test -- --run --pool=threads` — 9 tests, 0 failures.
- Frontend: `npm run build` — production build passed.
- Backend: Maven 3.9.9 `test` — 161 tests, 0 failures/errors; 32 environment-gated MySQL tests skipped.
- Isolated MySQL 8.4.13: `scripts/Test-AccountDatabase.ps1` — 162 tests, 0 failures/errors; 23 unrelated environment-gated MySQL tests skipped.
- `AccountDatabaseMySqlTest` ran against the isolated MySQL instance — 10 tests, 0 skipped, including concurrent administrator protection.

The isolated run evidence is retained in the ignored local directory
`.local/account-database-tests/2dbd282c4620/`; it contains no production migration execution.

## Covered review boundaries

- Post-authentication account recheck exception invalidates the newly created session, removes its registry entry, clears CSRF, and clears the security context.
- Session destruction/timeout listener removes the registry entry.
- Multiple registered sessions are revoked; old GET and old-CSRF POST both return `401 AUTH_REQUIRED`; re-enabling does not revive an old session.
- Revocation is scheduled after commit and is not performed on rollback.
- Admin list/status `401` clears identity, cached accounts, and CSRF without replaying the status write.
- Two real MySQL transactions attempting to disable the two active administrators cannot leave zero active administrators.

## Not claimed

- The 23 skipped tests belong to the event-lock and registration-storage MySQL suites and were not represented as passing.
- No production database migration or PR merge was performed.
