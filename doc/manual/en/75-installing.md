\newpage

# Installing

This chapter describes a production installation of [**billetsys**][billetsys] from a release archive on one Linux host. Two archive types are available: an OS-independent JVM package and a native Linux package for `x86_64` or `aarch64`. Both contain the backend and the built frontend; the **Building** chapter describes how they are built.

The repository does not ship a systemd unit, reverse proxy configuration, or production Keycloak realm. The examples below are starting points and are marked where they are recommendations rather than files from this repository.

## Requirements

* A Linux host. The native package needs Linux on `x86_64` or `aarch64`; the JVM package needs a 64-bit JVM, Java 25
* [PostgreSQL][postgresql] reachable from the host
* [Keycloak][keycloak] in production mode, reachable from both the backend and the browser
* A PKCS12 TLS key store, even when a reverse proxy terminates TLS
* A DNS name for the installation
* `sha256sum` and `tar` to verify and unpack the release archive

The repository's development stack uses PostgreSQL 19 and Keycloak 26.8.2. Test your chosen PostgreSQL version before putting it into production.

## Download and verify

Download the release archive for your installation and `SHA256SUMS` from the [releases][releases] page:

* JVM package: `billetsys-<version>.tar.gz`
* Native package: `billetsys-<version>-linux-<arch>.tar.gz`, where `<arch>` is `x86_64` or `aarch64` (use `uname -m`)

```sh
sha256sum --ignore-missing -c SHA256SUMS
```

The JVM archive contains a top-level directory `billetsys-<version>` with `quarkus-app/` (the Quarkus application, including the built frontend and the manual), `README.md`, and `LICENSE`. The native archive contains a top-level directory `billetsys-<version>-linux-<arch>` with:

* `bin/billetsys` — the native executable, with the Quarkus AWT runtime `lib*.so` libraries in the same directory
* `README.md`
* `LICENSE`

Create the installation directory and unpack the archive, substituting the filename for your package:

```sh
sudo mkdir -p /opt/billetsys
sudo tar -xzf billetsys-<version>.tar.gz -C /opt/billetsys --strip-components=1
```

For the native package, use `sudo tar -xzf billetsys-<version>-linux-$(uname -m).tar.gz -C /opt/billetsys --strip-components=1` instead.

After unpacking, the JVM entry point is `/opt/billetsys/quarkus-app/quarkus-run.jar` and the native entry point is `/opt/billetsys/bin/billetsys`. The native package does not need Java on the host; keep its `lib*.so` files in `/opt/billetsys/bin` beside the binary.

## PostgreSQL

Create a database and a user for billetsys. The defaults in `application.properties` are:

* Database: `ticketdb`
* User: `ticketdb`
* Password: `ticketdb`
* Host: `localhost`
* Port: `5432`

The JDBC URL is `jdbc:postgresql://${DB_HOST}:${DB_PORT}/ticketdb`. The username and password are fixed in `application.properties`, but Quarkus's standard environment variables override them:

* `QUARKUS_DATASOURCE_USERNAME`
* `QUARKUS_DATASOURCE_PASSWORD`
* `QUARKUS_DATASOURCE_JDBC_URL`

Set `QUARKUS_DATASOURCE_JDBC_URL` when the database name or connection parameters differ from the default URL.

For example, using a dedicated database user:

```sh
sudo -u postgres psql <<'SQL'
CREATE USER billetsys WITH PASSWORD 'change-this-password';
CREATE DATABASE ticketdb OWNER billetsys;
SQL
```

Then set `QUARKUS_DATASOURCE_USERNAME=billetsys` and `QUARKUS_DATASOURCE_PASSWORD=change-this-password` in the environment file.

On startup, Flyway applies `R__schema.sql` (`src/backend/main/resources/db/migration`) and Hibernate validates the schema (`quarkus.hibernate-orm.schema-management.strategy=validate`). Existing databases without Flyway history are baselined at version `0` before the repeatable schema script runs. The application seeds countries, timezones, the support catalog, and the installation row. Sample users, companies, and tickets are only created when `billetsys.seed.sample-data` is `true`; it is `false` outside the development and test profiles, so a production installation does not create the development test accounts.

Because the schema is updated automatically, always back up the database before an upgrade.

## Keycloak

Keycloak is required. billetsys validates OIDC bearer tokens from Keycloak, and the frontend signs users in with `keycloak-js`.

The backend uses these settings:

```properties
quarkus.oidc.auth-server-url=${KEYCLOAK_SERVER_URL:http://localhost:8180}/realms/${KEYCLOAK_REALM_NAME:billetsys}
quarkus.oidc.client-id=${KEYCLOAK_BACKEND_CLIENT_ID:billetsys-backend}
quarkus.oidc.credentials.secret=${KEYCLOAK_BACKEND_CLIENT_SECRET:123456}
quarkus.oidc.application-type=service
quarkus.oidc.roles.role-claim-path=realm_access/roles
quarkus.oidc.token.principal-claim=sub
quarkus.oidc.roles.source=accesstoken
```

Create a production realm whose name matches `KEYCLOAK_REALM_NAME` (default `billetsys`). The realm needs these realm roles:

* `user`
* `support`
* `superuser`
* `tam`
* `admin`

Create two OpenID Connect clients in that realm:

* **Backend client** — a confidential client (`Client authentication` enabled, not a public client) whose client ID and secret match `KEYCLOAK_BACKEND_CLIENT_ID` and `KEYCLOAK_BACKEND_CLIENT_SECRET`. The repository's development template (`contrib/keycloak/keycloak-realm.template.json`) also enables service accounts, authorization services, direct access grants, and standard flow, and sets redirect URIs to `${BACKEND_URL}/*` and web origins to `${BACKEND_URL}`.
* **Frontend client** — a public client whose client ID matches `KEYCLOAK_FRONTEND_CLIENT_ID` (default `billetsys-frontend`). Enable Standard Flow, disable Direct Access Grants and Implicit Flow, and set the PKCE code challenge method to `S256`. Set Valid Redirect URIs to `<public-url>/*` and Web Origins to `<public-url>` for the public URL of the installation, as the development template does with `${FRONTEND_URL}/*` and `${FRONTEND_URL}`.

The backend reads the realm roles from `realm_access/roles`. On the first authenticated request it provisions or updates the application user: the `admin`, `support`, `tam`, and `superuser` realm roles set the application user type, `user` is the default role, and the application keeps `external` and `participant` types that are set inside the application itself. Assign the `admin` realm role to the first administrator. The repository's `contrib/keycloak/README.md` documents this role mapping.

The admin-console steps for creating realms, roles, clients, and users are not specific to this repository; follow the official [Keycloak server administration guide][keycloak-admin]. The repository's `contrib/keycloak` realm template and `compose.yaml` are a development setup: they use `start-dev` and contain test accounts with known passwords. Do not use that realm in production.

### Frontend Keycloak settings are runtime-configured

The frontend fetches its Keycloak settings from the backend's public `/api/public/frontend-config` endpoint when it loads. The backend builds that response from:

* `KEYCLOAK_SERVER_URL` — default `http://localhost:8180`
* `KEYCLOAK_REALM_NAME` — default `billetsys`
* `KEYCLOAK_FRONTEND_CLIENT_ID` — default `billetsys-frontend`

The release archives do not bake these values into the frontend. Set the environment variables for the backend service and restart billetsys; no frontend rebuild is required. `src/frontend/.env` with `VITE_KEYCLOAK_*` is only a development fallback when the Vite dev server cannot reach the backend.

## Configuration

The application reads its configuration from environment variables. The backend settings below come from `src/backend/main/resources/application.properties`.

| Variable | Default | Purpose |
|---|---|---|
| `DB_HOST` | `localhost` | PostgreSQL host |
| `DB_PORT` | `5432` | PostgreSQL port |
| `QUARKUS_DATASOURCE_USERNAME` | `ticketdb` | Database user |
| `QUARKUS_DATASOURCE_PASSWORD` | `ticketdb` | Database password |
| `QUARKUS_DATASOURCE_JDBC_URL` | `jdbc:postgresql://${DB_HOST}:${DB_PORT}/ticketdb` | Full JDBC URL; overrides `DB_HOST` and `DB_PORT` |
| `HTTP_PORT` | `8080` | HTTP listen port |
| `HTTPS_PORT` | `8443` | HTTPS listen port |
| `TLS_KEYSTORE_PATH` | `src/backend/main/resources/tls/server-keystore.p12` | PKCS12 key store path; required at startup; set an absolute path in production |
| `TLS_KEYSTORE_PASSWORD` | `changeit` | Key store password |
| `KEYCLOAK_SERVER_URL` | `http://localhost:8180` | Keycloak base URL; the application appends `/realms/<realm>` |
| `KEYCLOAK_REALM_NAME` | `billetsys` | Keycloak realm |
| `KEYCLOAK_FRONTEND_CLIENT_ID` | `billetsys-frontend` | Public frontend client ID returned by `/api/public/frontend-config` |
| `KEYCLOAK_BACKEND_CLIENT_ID` | `billetsys-backend` | Backend client ID |
| `KEYCLOAK_BACKEND_CLIENT_SECRET` | `123456` | Backend client secret |
| `TICKET_SCHEDULER_TIMEZONE` | `UTC` | Scheduler timezone |

The default TLS key store path is relative to the working directory and points into the source tree. It is not a production path. Set `TLS_KEYSTORE_PATH` to an absolute path such as `/etc/billetsys/server-keystore.p12`.

### Mail

Outgoing mail is mocked by default (`MAIL_MOCK=true`). Set `MAIL_MOCK=false` and configure the Quarkus mailer in production. The example file `.env.example` lists these settings:

| Variable | Default | Purpose |
|---|---|---|
| `MAIL_FROM` | `no-reply@billetsys.local` | Sender address |
| `MAIL_MOCK` | `true` | When `true`, outgoing mail is mocked |
| `QUARKUS_MAILER_HOST` | not set by this repository | SMTP host |
| `QUARKUS_MAILER_PORT` | not set by this repository | SMTP port |
| `QUARKUS_MAILER_USERNAME` | not set by this repository | SMTP user |
| `QUARKUS_MAILER_PASSWORD` | not set by this repository | SMTP password |
| `QUARKUS_MAILER_START_TLS` | not set by this repository | SMTP STARTTLS mode |
| `QUARKUS_MAILER_SSL` | not set by this repository | SMTP SSL mode |

Incoming mail is disabled by default. To enable the incoming mail endpoint, set `MAIL_INCOMING_ENABLED=true` and a long random `MAIL_INCOMING_TOKEN`.

Mailbox polling is disabled by default:

| Variable | Default | Purpose |
|---|---|---|
| `MAILBOX_ENABLED` | `false` | Enable IMAP mailbox polling |
| `MAILBOX_POLL_INTERVAL` | `5m` | Poll interval |
| `MAILBOX_PROTOCOL` | `imap` | Mailbox protocol |
| `MAILBOX_HOST` | empty | Mailbox host |
| `MAILBOX_PORT` | `993` | Mailbox port |
| `MAILBOX_USERNAME` | empty | Mailbox user |
| `MAILBOX_PASSWORD` | empty | Mailbox password |
| `MAILBOX_FOLDER` | `INBOX` | Mailbox folder |
| `MAILBOX_SSL` | `true` | Use SSL |
| `MAILBOX_STARTTLS` | `false` | Use STARTTLS |
| `MAILBOX_UNREAD_ONLY` | `true` | Process only unread messages |
| `MAILBOX_DELETE_AFTER_PROCESS` | `false` | Delete processed messages |

### CAPTCHA

CAP is optional. Its settings default to empty:

| Variable | Default | Purpose |
|---|---|---|
| `CAP_API_ENDPOINT` | empty | CAP API endpoint |
| `CAP_SITEVERIFY_URL` | empty | CAP site verify URL |
| `CAP_SECRET_KEY` | empty | CAP secret key |

## Service user and directories

The service runs as a dedicated unprivileged `billetsys` user. Create the user and directories before generating the TLS key store:

```sh
sudo useradd --system --user-group --home-dir /opt/billetsys --shell /usr/sbin/nologin billetsys
sudo install -d -o root -g root -m 755 /opt/billetsys
sudo install -d -o root -g billetsys -m 750 /etc/billetsys
```

Keep `/opt/billetsys` owned by `root`. The service only needs to read the unpacked application, and a root-owned directory prevents the service user from replacing `quarkus-app`.

## TLS and reverse proxy

The application enables both HTTP and HTTPS by default:

* HTTP on `HTTP_PORT` (default `8080`)
* HTTPS on `HTTPS_PORT` (default `8443`)
* TLSv1.3 only
* `quarkus.http.insecure-requests=enabled`, so HTTP is not redirected to HTTPS automatically

A readable PKCS12 key store is required at startup in every arrangement. Quarkus's TLS registry validates the `quarkus.tls.app` configuration at startup, so the application does not start if `TLS_KEYSTORE_PATH` points to a missing or unreadable file, even when the HTTPS listener is disabled.

A minimal self-signed PKCS12 key store for testing (use a key store with a CA-issued certificate in production):

```sh
sudo keytool -genkeypair \
  -alias billetsys \
  -keyalg RSA -keysize 2048 \
  -storetype PKCS12 \
  -keystore /etc/billetsys/server-keystore.p12 \
  -storepass 'change-this-password' \
  -keypass 'change-this-password' \
  -dname "CN=billetsys.example.com" \
  -validity 3650
```

Set `TLS_KEYSTORE_PATH=/etc/billetsys/server-keystore.p12` and `TLS_KEYSTORE_PASSWORD=change-this-password` to match. Restrict the file to the service user and root, for example with `sudo chown root:billetsys /etc/billetsys/server-keystore.p12` and `sudo chmod 640 /etc/billetsys/server-keystore.p12`.

There are two common production arrangements. Both are recommendations; the repository does not ship a reverse proxy configuration.

**Terminate TLS in billetsys.** Create or install a PKCS12 key store, copy it to a path readable by the service user, and set `TLS_KEYSTORE_PATH` and `TLS_KEYSTORE_PASSWORD`. Open the HTTPS port and firewall the HTTP port if HTTP should not be reachable.

**Terminate TLS at a reverse proxy.** Run nginx, Caddy, or another proxy on ports 80 and 443, proxy to `http://127.0.0.1:8080`, and keep the application's HTTP and HTTPS ports firewalled from outside the host. You still need a PKCS12 key store at `TLS_KEYSTORE_PATH` because the TLS registry validates it at startup. Either keep the HTTPS listener on `HTTPS_PORT` and firewall it, or disable the listener by setting `QUARKUS_HTTP_TLS_CONFIGURATION_NAME` to an empty value (`quarkus.http.tls-configuration-name=`); the HTTP listener remains on `HTTP_PORT`. Do not use `QUARKUS_HTTP_SSL_PORT=0` to disable HTTPS: in Quarkus 4.0.2 it selects a random HTTPS port instead. Ensure the proxy forwards the public host and scheme correctly and test login redirects through the proxy.

The maximum request body size is 200 MB (`quarkus.http.limits.max-body-size=200M`). If a reverse proxy is used, its upload limit must be at least as large.

## systemd service

The repository does not ship a systemd unit. The following is an example unit for the dedicated `billetsys` user created above. Adjust the paths and the `ExecStart` command to match the host and the installed package.

Create `/etc/billetsys/billetsys.env` with mode `640`, owned by `root:billetsys`, and put the production environment variables there. Protect it because it contains the database password, Keycloak client secret, and TLS key store password.

Example `/etc/systemd/system/billetsys.service` for the JVM package:

```ini
[Unit]
Description=billetsys
After=network-online.target
Wants=network-online.target

[Service]
User=billetsys
Group=billetsys
WorkingDirectory=/opt/billetsys
EnvironmentFile=/etc/billetsys/billetsys.env
ExecStart=/usr/bin/java -jar /opt/billetsys/quarkus-app/quarkus-run.jar
Restart=on-failure
SuccessExitStatus=143

[Install]
WantedBy=multi-user.target
```

For the native package, replace `ExecStart` with:

```ini
ExecStart=/opt/billetsys/bin/billetsys
```

The service needs read access to the key store and write access to the Java temporary directory. The default upload directory is `${java.io.tmpdir}/billetsys-uploads`; attachments themselves are stored in PostgreSQL, so the temporary upload directory does not hold persistent data.

## First start

Enable and start the service:

```sh
sudo systemctl daemon-reload
sudo systemctl enable --now billetsys
sudo journalctl -u billetsys -f
```

The public branding endpoint can be used to check that the HTTP listener is responding:

```sh
curl -fsS http://127.0.0.1:8080/api/public/branding
```

Open the public URL of the installation, sign in through Keycloak with a user that has the `admin` realm role, and confirm the first login provisions the application user.

There are no development test accounts in a production installation. The test accounts in `README.md` and `contrib/keycloak` exist only in the development setup.

## Upgrades

1. Back up the database.
2. Download and verify the new release archive.
3. Stop the service:

   ```sh
   sudo systemctl stop billetsys
   ```

4. Replace the application files, keeping `/etc/billetsys` and the key store. For the JVM package:

   ```sh
   sudo mv /opt/billetsys/quarkus-app /opt/billetsys/quarkus-app.previous
   sudo tar -xzf billetsys-<version>.tar.gz -C /opt/billetsys --strip-components=1
   ```

   For the native package:

   ```sh
   sudo mv /opt/billetsys/bin /opt/billetsys/bin.previous
   sudo tar -xzf billetsys-<version>-linux-$(uname -m).tar.gz -C /opt/billetsys --strip-components=1
   ```

5. Start the service and check the logs:

   ```sh
   sudo systemctl start billetsys
   sudo journalctl -u billetsys -f
   ```

Hibernate updates the database schema at startup. Because the application does not use a versioned migration tool in this repository, restore the database backup if an upgrade fails. The previous application directory is still available at `/opt/billetsys/quarkus-app.previous` or `/opt/billetsys/bin.previous`; stop the service, remove the failed directory, move the previous directory back, restore the database backup, and start the service. After a successful upgrade, remove the `.previous` directory.

Frontend Keycloak settings are read at runtime from the environment, so upgrading the archive does not change them. To change them, update `/etc/billetsys/billetsys.env` and restart the service.

## Backups

Back up:

* The PostgreSQL database, including attachments, which are stored in the `attachments` table as `bytea` data.
* `/etc/billetsys/billetsys.env` and any other secret files.
* The TLS key store.

A custom-format PostgreSQL backup can be created with:

```sh
pg_dump -Fc -U ticketdb -h localhost ticketdb > billetsys-$(date +%F).dump
```

This uses the documented default database user. If you created a dedicated user such as `billetsys`, replace `-U ticketdb` with that user. Restore it with `pg_restore`. The temporary upload directory is not part of a backup.

## Health and troubleshooting

There are currently no health or metrics endpoints in this repository. `application.properties` lists `/health/*` and `/metrics` as public paths, but no health or metrics extension or resource provides them. Use the service status, logs, and a request to `/api/public/branding` for a basic check.

| Symptom | What to check |
|---|---|
| Startup fails with a database error | `DB_HOST`, `DB_PORT`, `QUARKUS_DATASOURCE_*`, PostgreSQL reachability, and user permissions |
| Native binary fails to start | Check that the archive matches `uname -m` (`x86_64` or `aarch64`) and that the `lib*.so` files remain in `/opt/billetsys/bin` beside `billetsys` |
| Startup fails with `NoSuchFileException` for `server-keystore.p12` | `TLS_KEYSTORE_PATH` must point to a readable PKCS12 key store, even when HTTPS is disabled |
| Browser redirects to `http://localhost:8180` | The frontend gets its settings from `/api/public/frontend-config`; check `KEYCLOAK_SERVER_URL`, `KEYCLOAK_REALM_NAME`, and `KEYCLOAK_FRONTEND_CLIENT_ID` and restart billetsys |
| Login fails or API returns `401` | `KEYCLOAK_SERVER_URL`, `KEYCLOAK_REALM_NAME`, client IDs, client secret, and that the backend can reach Keycloak |
| Authenticated user gets `403` | The user's Keycloak realm roles; the backend reads `realm_access/roles` |
| TLS handshake fails | Absolute `TLS_KEYSTORE_PATH`, `TLS_KEYSTORE_PASSWORD`, PKCS12 format, and that the client supports TLSv1.3 |
| Uploads fail with `413` | The 200 MB body limit and the reverse proxy's upload limit |
| Port already in use | `HTTP_PORT` and `HTTPS_PORT` |
| Mail is not sent | `MAIL_MOCK=false` and the `QUARKUS_MAILER_*` settings |
| Mailbox polling does not run | `MAILBOX_ENABLED=true` and the `MAILBOX_*` settings |
