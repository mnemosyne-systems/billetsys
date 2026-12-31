\newpage

# Building

## Requirements

* [Java](https://openjdk.org/) 25
* [Maven](https://maven.apache.org/)
* [Node.js](https://nodejs.org/) 24 and npm
* [Python](https://www.python.org/) 3
* make
* [Git](https://git-scm.com/)
* [Podman](https://podman.io/) or [Docker](https://www.docker.com/), with compose (`podman-compose`, `podman compose` or `docker compose`)
* [pandoc](https://pandoc.org/) with the [Eisvogel](https://github.com/Wandmalfarbe/pandoc-latex-template) template and xelatex, to build the manual

## First run

From the repository root, copy the example environment file:

```sh
cp .env.example .env
```

In development `.env` is optional: without it outgoing email is mocked and CAPTCHA is off. Fill it in to test CAPTCHA or real SMTP delivery.

Start everything:

```sh
make full
```

This starts PostgreSQL 19, Keycloak, CAP and Valkey with `podman-compose`, `podman compose` or `docker compose`, runs the checks and tests, builds the manual when pandoc is installed, and starts billetsys at <http://localhost:5173>.

Keycloak runs at <http://localhost:8180> with the `billetsys` realm, which is generated from `contrib/keycloak/keycloak-realm.template.json` and `contrib/keycloak/.env-keycloak`.

PostgreSQL listens on `127.0.0.1:5432` with database, user and password `ticketdb`. Only `DB_HOST` and `DB_PORT` can be changed, through environment variables.

When pandoc, the Eisvogel template or xelatex is missing, `make full` says that it skipped the
manual and starts the application anyway. `make docs` still fails in that case.

Sign in with one of the development only test accounts, such as `admin` / `admin`. The accounts
are listed in `README.md`.

## Keycloak

Keycloak is required. `make platform-start`, which `make full` runs, starts it at
<http://localhost:8180>, listening on all addresses, with the `billetsys` realm imported from
`contrib/keycloak/keycloak-realm.json`.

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
make run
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

## Release artifacts

The release workflow builds an OS-independent JVM package and native Linux packages, and creates a draft GitHub release. The release assets are:

* `billetsys-<version>.tar.gz` — OS-independent JVM package; contains `billetsys-<version>/quarkus-app/`, `README.md`, and `LICENSE`
* `billetsys-<version>-linux-x86_64.tar.gz` and `billetsys-<version>-linux-aarch64.tar.gz` — native packages; each contains `billetsys-<version>-linux-<arch>/bin/billetsys`, the Quarkus AWT runtime `lib*.so` libraries beside it, `README.md`, and `LICENSE`
* `SHA256SUMS` — checksums for the archives
* `billetsys-en.pdf` — the manual, attached to the draft release manually before it is published

The JVM archive is built with `mvn -B package` on Java 25 with the Node.js version from `src/frontend/.nvmrc`. Unpack it on a host with Java 25 and start `quarkus-app/quarkus-run.jar`.

The native archives are built with the `native` Maven profile in a [Mandrel][mandrel] container image on Java 25, so Podman or Docker must be running. Locally, run

```sh
make bundle
```

to build the native binary and pack `target/billetsys-<version>-linux-<arch>.tar.gz`. `make native` builds the binary without packing it. The native executable contains the backend and built frontend and does not need a JVM on the host. Keep the `lib*.so` files next to the binary because PDF generation uses Java2D/AWT. Native resources and DTOs are configured for reflection, and the release workflow builds the `x86_64` and `aarch64` packages on matching GitHub runners. The **Installing** chapter covers both production setups.

## Releases

A release is driven by a Git tag `<version>`, such as `0.5.0`, that matches the version in `pom.xml`. The tag must point to a commit whose pom version is the release version, not `-SNAPSHOT`:

1. Change `pom.xml` from the current `<version>-SNAPSHOT` to the release version.
2. Commit that change.
3. Create and push the tag, for example:

   ```sh
   git tag 0.5.0
   git push origin 0.5.0
   ```

4. After the release, change `pom.xml` to the next `<version>-SNAPSHOT` and commit it.

Pushing the tag runs `.github/workflows/release.yml`. The workflow builds the JVM package with `mvn -B package`, builds the native packages on `ubuntu-24.04` and `ubuntu-24.04-arm`, checks that the tag equals the pom version, and creates a **draft** GitHub release with the archives, `SHA256SUMS`, and generated release notes. Attach `billetsys-en.pdf` and publish the draft from the GitHub releases page.

Running the workflow by hand from the **Actions** tab builds the JVM and native archives as workflow artifacts only and does not create a release.

### Keycloak settings

The frontend reads its Keycloak settings at runtime from the backend's public `/api/public/frontend-config` endpoint. The backend takes them from `KEYCLOAK_SERVER_URL`, `KEYCLOAK_REALM_NAME`, and `KEYCLOAK_FRONTEND_CLIENT_ID`; see the **Installing** chapter. The release workflow does not bake Keycloak values into the frontend, so one archive works with different production Keycloak settings without rebuilding. `src/frontend/.env` with `VITE_KEYCLOAK_*` is only a development fallback when the Vite dev server cannot reach the backend.

## Frontend packaging

The frontend source lives in `src/frontend`.

In development mode, Quinoa starts the Vite dev server on <http://localhost:5173>, which is the
address to open. Vite serves page loads, its own files and the files in `src/frontend/public`,
and forwards every other request to the backend at <http://localhost:8080>, or at
`BILLETSYS_BACKEND_URL` when set.

The backend on <http://localhost:8080> works too. There, Quinoa gets the frontend's pages and
files from Vite.

### Signing in from another machine

Browsers only allow the Keycloak sign-in over HTTPS or on `localhost`. The Vite dev server therefore
also listens on HTTPS port 5443. From another machine, open `https://<address>:5443` and accept the
self-signed certificate. Pages opened at `http://<address>:5173` redirect there. Keycloak's `/realms` and `/resources` are served on the same address.

To open it by host name instead of IP address, add the name to `src/frontend/.env`, separating
several names with commas:

```sh
BILLETSYS_ALLOWED_HOSTS=myhost
```

During packaging, Quinoa builds the frontend into `src/frontend/dist` and stages the packaged
frontend assets under `target/quinoa/build`.

## Makefile

The targets are

* `all` - Clean, format, build and run (Default)
* `clean` - Clean
* `format` - Format the source code
* `run` - Run in development mode
* `test` - Run test cases
* `native` - Build the native binary
* `bundle` - Build and pack the native release archive
* `docs` - Generate documentation
* `docs-optional` - Generate documentation, or say why it was skipped
* `setup` - Install frontend dependencies and the Git hooks
* `keycloak-realm` - Generate the Keycloak realm file
* `platform-start` - Generate the Keycloak realm file and start compose services (PostgreSQL + Keycloak + CAP + Valkey)
* `platform-stop` - Stop and remove the compose containers, keeping their data
* `reset` - Stop the compose services and delete the PostgreSQL and Valkey data, after confirmation
* `full` - Run everything (platform-start, clean, format, test, docs-optional, run)

`platform-start`, `platform-stop` and `reset` choose the container runtime with the same rule:
`podman-compose`, else `podman compose` when it can reach Podman, else `docker compose` when it can
reach Docker.
