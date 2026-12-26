# julnow-auth-service
JulNow auth microservice: register, login, JWT, OTP

Port 8081, database `julnow_auth` (Postgres on localhost:5433, see julnow-infra).

## Run

Start the database first (`docker compose up -d postgres` in julnow-infra), then:

```powershell
.\gradlew.bat bootRun
```

`bootRun` uses the `dev` profile. Without it the service needs `JWT_SECRET` and `INTERNAL_API_SECRET` (the same text as in
listing-service and booking-service, 32 characters or more). `LISTING_SERVICE_URL` is `http://localhost:8082` by default.
In `dev` the OTP codes are written in the log, no email is sent.

## Demo users (dev only)

With the `dev` profile, `config/DemoUserSeeder` adds these users when their email is not there yet.
A user that is already there is never changed, only the trial of an owner starts again. Nobody here is a real person.

| Email | Role | Id |
|---|---|---|
| `owner.dara@example.com` | OWNER | 1001 |
| `owner.vuthy@example.com` | OWNER | 1002 |
| `tenant.sophea@example.com` | TENANT | next free id |
| `tenant.bopha@example.com` | TENANT | next free id |
| `tenant.john@example.com` | TENANT | next free id |

Password for all of them: `JulnowDemo2027`. **Only for your own laptop**, never use it on a real server.

- The emails are verified, so they can log in right away.
- Dara (1001) is on PRO, paid with a test card at the first start. Vuthy (1002) stays on the trial.
- Every start of auth-service sets the trial of an owner to 14 days from now. Only when the id and the email are the
  ones above and the plan is still TRIAL with status TRIALING.
- The demo listings in listing-service belong to the owner ids 1001 and 1002, that is why these two are fixed.
  If another user already has one of these ids, the log shows a warning and that owner is not added.
  The same when the email of the owner is already there with another id: a warning, nothing is added, and the demo
  listings of that id have no real owner.
