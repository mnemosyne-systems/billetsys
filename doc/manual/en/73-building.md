\newpage

# Building

## Requirements

* Java 25 and Maven
* Node.js 24 and npm
* Podman with `podman-compose`, or Docker with `docker compose`
* Python 3
* Pandoc and the Eisvogel template, for `make docs`

## First run

From the repository root

```sh
make full
```

This starts the compose services, including PostgreSQL 19, runs the checks and tests,
generates the manual and starts the application at <http://localhost:5173>.

Sign in with one of the development only test accounts, such as `admin` / `admin`. The accounts
are listed in `README.md`.

## Keycloak

Keycloak is required. `make platform-start` starts it at <http://localhost:8180>, listening on `127.0.0.1` only, with the
`billetsys` realm imported from `contrib/keycloak/keycloak-realm.json`.

That file is not in Git. `make platform-start` generates it from
`contrib/keycloak/keycloak-realm.template.json` and `contrib/keycloak/.env-keycloak`, and creates
`.env-keycloak` from `.env-keycloak.example` when it is missing. Edit `.env-keycloak` to change the
realm, for example to configure SMTP.

`make platform-start` also generates a random CAP admin key into `contrib/cap/.env-cap` when it is
missing.

Keycloak imports the realm only when its container is created, so after a change run

```sh
make platform-stop
make platform-start
```

The Keycloak administration console is at <http://localhost:8180/admin> with `admin` / `admin`.

The login pages use the `billetsys` theme from `contrib/keycloak/themes/billetsys`, which takes the
installation's name, logo and colors from the backend's public `/api/public/branding` endpoint, so
they match the branding set under **Owner**. See `contrib/keycloak/README.md`.

If the browser shows a Keycloak "Page not found" page, the realm was not imported. Run the two
commands above.

## Development workflow

[**billetsys**][billetsys] uses [Quarkus][quarkus] for the backend and integrates the React frontend
through [Quinoa][quinoa] and [Vite][vite].

For normal development, start the compose services with `make platform-start`, then the
application from the repository root with

```sh
mvn quarkus:dev
```

Keep this command running while you work. Backend changes are handled by Quarkus dev mode and
frontend changes are reloaded through the Vite dev server without rebuilding or restarting the
application.

Use

```sh
mvn clean quarkus:dev
```

only when you need to clear `target/` and force a fresh rebuild because local build output looks
stale or inconsistent.

## Production build

To create a production-style build from the repository root, run

```sh
mvn package
```

This packages the backend and frontend together.

Use

```sh
mvn clean package
```

only when you want to remove previous build output before packaging.

## Frontend packaging

The frontend source lives in `src/frontend`.

In development mode, Quinoa starts the Vite dev server on <http://localhost:5173>, which is the
address to open. Vite serves page loads, its own files and the files in `src/frontend/public`,
and forwards every other request to the backend at <http://localhost:8080>, or at
`BILLETSYS_BACKEND_URL` when set.

The backend on <http://localhost:8080> works too. There, Quinoa gets the frontend's pages and
files from Vite.

During packaging, Quinoa builds the frontend into `src/frontend/dist` and stages the packaged
frontend assets under `target/quinoa/build`.

## Makefile

The targets are

* `all` - Clean, format, build and run (Default)
* `clean` - Clean
* `format` - Format the source code
* `run` - Run in development mode
* `test` - Run test cases
* `docs` - Generate documentation
* `setup` - Install frontend dependencies and the Git hooks
* `keycloak-realm` - Generate the Keycloak realm file
* `platform-start` - Generate the Keycloak realm file and start compose services (PostgreSQL + Keycloak + CAP + Valkey)
* `platform-stop` - Stop and remove the compose containers, keeping their data
* `reset` - Stop the compose services and delete the PostgreSQL and Valkey data, after confirmation
* `full` - Run everything (platform-start, clean, format, test, docs, run)
