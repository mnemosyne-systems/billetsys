# Building billetsys

This document describes how to build the project, run it locally, and generate the manual documentation.

## Prerequisites

- Java 25
- Maven
- Node.js and npm
- Podman with `podman-compose`, or Docker with `docker compose`
- Pandoc
- Eisvogel Pandoc template (for PDF manual generation)

## Build the project

Install frontend dependencies before running frontend checks manually:

```bash
cd src/frontend
npm ci
```

Installing the frontend dependencies also installs the Git hooks
(`prepare` script in `src/frontend/package.json`). If your hooks do not
fire, reinstall them with:

```bash
make setup
```

## Git hooks

Hooks live in `.husky/` and run the same checks as CI so contributors
catch failures locally before pushing:

* `pre-commit` (fast, on staged files only): `lint-staged` for changes
  under `src/frontend/`, and `mvn -B validate` (Java formatter check)
  when Java sources are staged.
* `pre-push` (full CI mirror): `npm run check` (ESLint + type-check +
  Prettier) and `mvn -B test`.

Bypass a hook once with `git commit --no-verify` or
`git push --no-verify` (CI will still run the checks).

```bash
mvn package
```

This produces the application artifacts in `target/`.

Use `mvn clean package` only when you want to remove previous build output before packaging.

## PostgreSQL

`make platform-start` runs PostgreSQL 19 in a container on `127.0.0.1:5432` with database,
user and password `ticketdb`, matching `src/backend/main/resources/application.properties`.
Its data is kept in the `billetsys-postgres` volume.

## Running billetsys

### Basic: run support services with Compose and start billetsys

From the project root, start the local support services with `make platform-start`. This will automatically detect and use either Podman Compose or Docker Compose:

```bash
make platform-start
```

The root `compose.yaml` starts:

- `postgres` (PostgreSQL 19) on `127.0.0.1:5432`, database, user and password `ticketdb`
- `cap` on `http://127.0.0.1:3000`
- `valkey` for CAP storage
- `keycloak` on `http://127.0.0.1:8180`

The published ports listen on `127.0.0.1` only.

Then start billetsys itself in development mode:

```bash
mvn quarkus:dev
```

Quarkus dev mode starts the React frontend through Quinoa. The Vite dev server handles frontend
live reload, so React changes should appear without rebuilding or restarting the backend.

The application is available at:

- http://localhost:5173

### Advanced: run services manually

If you prefer not to use Compose, run each dependency yourself and point billetsys at those services with the environment variables documented below.

Set up PostgreSQL with a database and user `ticketdb` (password `ticketdb`), see
[DEVELOPERS.md](DEVELOPERS.md), or point `DB_HOST` and `DB_PORT` at your own server:

```bash
createuser -P ticketdb
createdb -E UTF8 -O ticketdb ticketdb
```

If you want real forgot-password emails to be delivered, or need to configure the CAP widget, refer to the **Password Reset** chapter in the manual (`doc/manual/en/25-password-reset.md`).

Then start billetsys in development mode:

```bash
mvn quarkus:dev
```

### CAP Docker Compose settings

The local CAP container needs these Compose environment values:

- `ADMIN_KEY`: Admin password for the CAP service, taken from `CAP_ADMIN_KEY`. `make platform-start` generates a random 64-character key into `contrib/cap/.env-cap` (not in Git) when the file is missing. To run Compose directly, pass the file with `--env-file contrib/cap/.env-cap`.
- `REDIS_URL`: CAP storage connection string. The provided Compose file uses `redis://valkey:6379`.

### Application environment variables

To configure the application for local development, copy `.env.example` to `.env` in the repository root and fill out the necessary secrets. Quarkus automatically loads the `.env` file on startup.

Configure the following environment variables when running locally or in deployed environments:

- `APP_PUBLIC_BASE_URL`: Public base URL used in password reset links, for example `http://localhost:8080` locally or your production HTTPS URL.
- `MAIL_FROM`: Sender address used for forgot-password emails.
- `MAIL_MOCK`: Set to `true` for local development if you do not want to send real email. Set it to `false` when testing real SMTP delivery.

For CAP widget setup and real SMTP configuration details, refer to the **Password Reset** chapter in the manual (`doc/manual/en/25-password-reset.md`).


## Frontend build integration

The frontend source lives in `src/frontend`.

- From the repository root, run `npm --prefix src/frontend run fix` to apply the shared frontend Prettier formatting and ESLint auto-fixes.
- From the repository root, run `npm --prefix src/frontend run check` to execute the frontend lint, type-check, and formatting checks used in CI.
- Install frontend dependencies with `npm ci` from `src/frontend`.
- Run `npm run fix` from `src/frontend` to apply Prettier formatting and ESLint auto-fixes in one step.
- Run `npm run check` from `src/frontend` to execute the frontend lint, type-check, and formatting checks used in CI.
- Run `npm run format` from `src/frontend` to apply the shared frontend formatting rules.
- Development mode: Quinoa proxies `/app` to the Vite dev server.
- Production packaging: Quinoa builds the frontend into `src/frontend/dist` and stages the
  packaged assets under `target/quinoa/build`.

Browser routes such as `/profile` and `/users/...` continue to work through the backend shell
handoff while static frontend assets stay under `/app`.

The old generated frontend folder under `src/backend/main/resources/META-INF/resources/app` is
legacy output from the previous Maven wiring and should not be treated as the active source of
truth for frontend assets.

## Run tests

```bash
mvn test
```

## Build documentation

Generate English manual HTML and PDF (Eisvogel) into `target/`:

```bash
mvn -Pmanual-docs generate-resources
```

If PDF generation fails with `Mismatched LaTeX support files detected`, refresh the XeLaTeX
format and rerun:

```bash
fmtutil-user --byfmt xelatex
```

If your TeX installation is managed system-wide and the user refresh does not help, rebuild the
system format instead with `sudo fmtutil-sys --byfmt xelatex`.

Generated files:

- `target/billetsys-en.html`
- `target/billetsys-en.pdf**

## Makefile

The `format` target installs frontend npm dependencies when they are missing or when
`src/frontend/package.json` or `src/frontend/package-lock.json` changes.

The targets are

* `all` - Clean, format, build and run (Default)
* `clean` - Clean
* `format` - Format the source code
* `run` - Run in development mode
* `test` - Run test cases
* `docs` - Generate documentation
* `platform-start` - Start compose services (PostgreSQL + CAP + Valkey + Keycloak)
* `platform-stop` - Stop and remove the compose containers, keeping their data
* `reset` - Stop the compose services and delete the PostgreSQL and Valkey data, after confirmation
* `full` - Run everything (platform-start, clean, format, test, docs, run)

The `platform-start`, `platform-stop` and `reset` targets use Podman when available, otherwise Docker.
