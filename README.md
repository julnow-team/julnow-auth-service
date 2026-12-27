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
A user that is already there is never changed, only the trial of an owner starts again. All accounts are only for
testing. The team accounts have the name of a team member, with an `example.com` email.

| Email | Role | Id |
|---|---|---|
| `owner.dara@example.com` | OWNER | 1001 |
| `owner.vuthy@example.com` | OWNER | 1002 |
| `tenant.sophea@example.com` | TENANT | next free id |
| `tenant.bopha@example.com` | TENANT | next free id |
| `tenant.john@example.com` | TENANT | next free id |
| `duon@example.com` | TENANT | next free id |
| `ki@example.com` | TENANT | next free id |
| `mean@example.com` | TENANT | next free id |
| `neak@example.com` | TENANT | next free id |
| `pon@example.com` | TENANT | next free id |
| `thol@example.com` | TENANT | next free id |
| `tun@example.com` | TENANT | next free id |
| `vy@example.com` | TENANT | next free id |
| `admin.finance@example.com` | ADMIN (FINANCE) | next free id |
| `admin.moderator@example.com` | ADMIN (MODERATOR) | next free id |
| `admin.support@example.com` | ADMIN (SUPPORT) | next free id |

Password for all of them: `julnow.demo.password` in `application-dev.yaml`. **Only for your own laptop**, never use it on a real server.

- The emails are verified, so they can log in right away.
- The admins can log in to the admin web with the email or the username (`admin.finance`, `admin.moderator`,
  `admin.support`). They are added only when an admin exists already. On a new database AdminSeeder adds the Super
  Admin first. If they are missing, start auth-service again.
  If the username is already taken, the log shows a warning and that admin is not added.
- Dara (1001) is on PRO, paid with a test card at the first start. Vuthy (1002) stays on the trial.
- Every start of auth-service sets the trial of an owner to 14 days from now. Only when the id and the email are the
  ones above and the plan is still TRIAL with status TRIALING.
- The demo listings in listing-service belong to the owner ids 1001 and 1002, that is why these two are fixed.
  If another user already has one of these ids, the log shows a warning and that owner is not added.
  The same when the email of the owner is already there with another id: a warning, nothing is added, and the demo
  listings of that id have no real owner.
