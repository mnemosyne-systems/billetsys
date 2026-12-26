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
<http://localhost:8180>, listening on `127.0.0.1` only, with the `billetsys` realm imported from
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

## Database migrations

Flyway applies versioned SQL scripts from `src/backend/main/resources/db/migration` at startup,
before Hibernate validates the schema. Hibernate no longer creates or updates tables.

Back up the database before upgrading and retain the backup until you have verified startup
and writes on the new version. Databases originating on 0.3.0 need the repair below before
Flyway starts. A direct upgrade skips V1 and fails validation on missing 0.4.0 tables.

An empty database runs `V1__initial_schema.sql`. A non-empty database without Flyway history
is baselined at version 1, which skips V1. With a 0.4.0 schema in place, this preserves
existing tables, records and identity counters. Later migrations run after the baseline,
and then Hibernate validates the schema. If validation fails, investigate the schema
mismatch before retrying. Keep Flyway clean disabled on existing installations.

### Upgrade a PostgreSQL database from 0.3.0

1. Back up the database and rehearse the upgrade on a restored copy. If you already
   attempted a direct upgrade, restore the pre-upgrade backup first because Flyway may
   have written its history even if validation failed.
2. Start 0.4.0 once against the database to create the new tables. After startup completes,
   stop Billetsys and keep other writers offline until the upgrade is complete.
3. Connect with `psql -X -v ON_ERROR_STOP=1` as the table owner, using the same schema as
   Billetsys (`public` by default). Run the transaction below. It adds identity generation
   only to the affected Billetsys tables and starts new identities above retained IDs.
   It also allows first-time Keycloak users to be created without a local password hash.

```sql
BEGIN;

DO $$
DECLARE
    app_schema text := current_schema();
    tbl text;
    identity_kind text;
    next_id bigint;
BEGIN
    IF to_regclass(format('%I.flyway_schema_history', app_schema)) IS NOT NULL THEN
        RAISE EXCEPTION 'Use the pre-Flyway backup for this repair';
    END IF;
    IF to_regclass(format('%I.custom_fields', app_schema)) IS NULL
       OR to_regclass(format('%I.events', app_schema)) IS NULL THEN
        RAISE EXCEPTION 'Start Billetsys 0.4.0 once before running this repair';
    END IF;

    FOREACH tbl IN ARRAY ARRAY[
        'articles', 'attachments', 'categories', 'companies', 'company_entitlements',
        'countries', 'cross_references', 'entitlements', 'installations', 'messages',
        'support_levels', 'ticket_import_batches', 'ticket_import_records', 'tickets',
        'timezones', 'users', 'versions'
    ] LOOP
        SELECT is_identity INTO STRICT identity_kind
        FROM information_schema.columns
        WHERE table_schema = app_schema AND table_name = tbl AND column_name = 'id';

        IF identity_kind = 'NO' THEN
            EXECUTE format('ALTER TABLE %I.%I ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY',
                           app_schema, tbl);
            EXECUTE format('SELECT greatest(coalesce(max(id), 0), 0) + 1 FROM %I.%I',
                           app_schema, tbl) INTO next_id;
            EXECUTE format('ALTER TABLE %I.%I ALTER COLUMN id RESTART WITH %s',
                           app_schema, tbl, next_id);
        END IF;
    END LOOP;

    EXECUTE format('ALTER TABLE %I.users ALTER COLUMN password_hash DROP NOT NULL', app_schema);
END $$;

COMMIT;
```

4. Start the Flyway-enabled version against the repaired database. Verify that an existing
   record is still accessible, a new record receives an ID, and a first-time Keycloak user
   can sign in. Keep the backup until those checks pass.

### Authoring migrations

Reference data and installation defaults remain managed by `AppSeeder`. Sample users and
tickets are created only when `billetsys.seed.sample-data=true`, as in development and tests.

For a schema change, add the next `V<number>__description.sql` script alongside the entity
change. Keep applied scripts unchanged, since Flyway checks their checksums. Make changes
compatible with both PostgreSQL and the H2 test database, or provide database-specific scripts
and locations when needed. Test upgrades with existing data as well as fresh installations.

V2 adds the nullable `users.preferred_language` column used by localization (#267). It also
accepts a column already created by Hibernate before Flyway was installed, keeping saved
preferences intact. Existing null values retain the application's English fallback. V1 stays
unchanged, so either feature can be installed first.

Run `mvn -B test` with or without Docker. Application tests use an isolated H2 database,
applying the same migrations before Hibernate validation. `DatabaseMigrationTest` additionally
starts PostgreSQL 18 when a Docker-compatible container service is available; its three tests
are skipped otherwise, including in the Docker-free Fedora cisys job. With Docker available,
`mvn -B test -Dtest=DatabaseMigrationTest` verifies fresh schemas, populated 0.4.0 upgrades and
adoption of existing language preferences. Check that these tests execute rather than skip
when validating PostgreSQL migrations. Frozen release fixtures are under
`src/backend/test/resources/db/legacy`. The test-only version 999 script checks that later
migrations execute and is outside the production migration location.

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
