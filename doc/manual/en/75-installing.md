\newpage

# Installing

This chapter describes a production installation of [**billetsys**][billetsys] from a release archive on one Linux host. The release archive contains the JVM package and the built frontend. Native executables are not verified yet; see the **Building** chapter.

The repository does not ship a systemd unit, reverse proxy configuration, or production Keycloak realm. The examples below are starting points and are marked where they are recommendations rather than files from this repository.

## Requirements

* A Linux host with a 64-bit JVM, Java 25, for the JVM package
* [PostgreSQL][postgresql] reachable from the host
* [Keycloak][keycloak] in production mode, reachable from both the backend and the browser
* A PKCS12 TLS key store, even when a reverse proxy terminates TLS
* A DNS name for the installation
* `sha256sum` and `tar` to verify and unpack the release archive

The repository's development stack uses PostgreSQL 19 and Keycloak 26.8.2. Test your chosen PostgreSQL version before putting it into production.

## Download and verify

Download the release archive and `SHA256SUMS` from the [releases][releases] page. The archive is named `billetsys-<version>.tar.gz`.

```sh
sha256sum --ignore-missing -c SHA256SUMS
```

The archive contains a top-level directory `billetsys-<version>` with:

* `quarkus-app/` — the Quarkus application, including the built frontend and the manual
* `README.md`
* `LICENSE`

Create the installation directory and unpack the archive:

```sh
sudo mkdir -p /opt/billetsys
sudo tar -xzf billetsys-<version>.tar.gz -C /opt/billetsys --strip-components=1
```

After unpacking, `/opt/billetsys/quarkus-app/quarkus-run.jar` is the application entry point.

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

On startup, Hibernate updates the schema (`quarkus.hibernate-orm.schema-management.strategy=update`), creates schemas when needed, and runs `init.sql`. The application seeds countries, timezones, the support catalog, and the installation row. Sample users, companies, and tickets are only created when `billetsys.seed.sample-data` is `true`; it is `false` outside the development and test profiles, so a production installation does not create the development test accounts.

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
* **Frontend client** — a public client whose client ID matches the frontend build setting `VITE_KEYCLOAK_CLIENT_ID` (default `billetsys-frontend`). Enable Standard Flow, disable Direct Access Grants and Implicit Flow, and set the PKCE code challenge method to `S256`. Set Valid Redirect URIs to `<public-url>/*` and Web Origins to `<public-url>` for the public URL of the installation, as the development template does with `${FRONTEND_URL}/*` and `${FRONTEND_URL}`.

The backend reads the realm roles from `realm_access/roles`. On the first authenticated request it provisions or updates the application user: the `admin`, `support`, `tam`, and `superuser` realm roles set the application user type, `user` is the default role, and the application keeps `external` and `participant` types that are set inside the application itself. Assign the `admin` realm role to the first administrator. The repository's `contrib/keycloak/README.md` documents this role mapping.

The admin-console steps for creating realms, roles, clients, and users are not specific to this repository; follow the official [Keycloak server administration guide][keycloak-admin]. The repository's `contrib/keycloak` realm template and `compose.yaml` are a development setup: they use `start-dev` and contain test accounts with known passwords. Do not use that realm in production.

### Frontend Keycloak settings are build-time

The frontend reads its Keycloak settings from Vite environment variables when the frontend is built:

* `VITE_KEYCLOAK_URL` — default `http://localhost:8180`
* `VITE_KEYCLOAK_REALM` — default `billetsys`
* `VITE_KEYCLOAK_CLIENT_ID` — default `billetsys-frontend`

These values are compiled into the frontend assets. They are not read from the backend's environment at runtime. The release workflow does not set these variables, so the frontend in the release archive uses the defaults above.

**Known limitation:** production use of the release archive currently requires rebuilding the frontend with the production Keycloak values. From a checkout of the repository, with Java 25 and Node.js 24 (from `src/frontend/.nvmrc`) available, run:

```sh
VITE_KEYCLOAK_URL=https://sso.example.com \
VITE_KEYCLOAK_REALM=billetsys \
VITE_KEYCLOAK_CLIENT_ID=billetsys-frontend \
mvn -B package
```

Then install the resulting `target/quarkus-app` directory in place of the `quarkus-app` directory from the release archive. If the browser is redirected to `http://localhost:8180`, the installed frontend was built with the default values.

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

## TLS and reverse proxy

The application enables both HTTP and HTTPS by default:

* HTTP on `HTTP_PORT` (default `8080`)
* HTTPS on `HTTPS_PORT` (default `8443`)
* TLSv1.3 only
* `quarkus.http.insecure-requests=enabled`, so HTTP is not redirected to HTTPS automatically

A readable PKCS12 key store is required at startup in every arrangement. Quarkus's TLS registry validates the `quarkus.tls.app` configuration at startup, so the application does not start if `TLS_KEYSTORE_PATH` points to a missing or unreadable file, even when the HTTPS listener is disabled.

A minimal self-signed PKCS12 key store for testing (use a key store with a CA-issued certificate in production):

```sh
keytool -genkeypair \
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

The repository does not ship a systemd unit. The following is an example unit for a dedicated `billetsys` user. Adjust the paths and Java executable to match the host.

Create the user and directories:

```sh
sudo useradd --system --user-group --home-dir /opt/billetsys --shell /usr/sbin/nologin billetsys
sudo install -d -o billetsys -g billetsys /opt/billetsys
sudo install -d -o root -g billetsys -m 750 /etc/billetsys
```

Create `/etc/billetsys/billetsys.env` with mode `640`, owned by `root:billetsys`, and put the production environment variables there. Protect it because it contains the database password, Keycloak client secret, and TLS key store password.

Example `/etc/systemd/system/billetsys.service`:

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

4. Replace the application directory, keeping `/etc/billetsys` and the key store:

   ```sh
   sudo mv /opt/billetsys/quarkus-app /opt/billetsys/quarkus-app.previous
   sudo tar -xzf billetsys-<version>.tar.gz -C /opt/billetsys --strip-components=1
   ```

5. Start the service and check the logs:

   ```sh
   sudo systemctl start billetsys
   sudo journalctl -u billetsys -f
   ```

Hibernate updates the database schema at startup. Because the application does not use a versioned migration tool in this repository, restore the database backup if an upgrade fails. The previous application directory is still available at `/opt/billetsys/quarkus-app.previous`; stop the service, remove the failed `/opt/billetsys/quarkus-app`, move `quarkus-app.previous` back to `quarkus-app`, restore the database backup, and start the service. After a successful upgrade, remove `quarkus-app.previous`.

If the new release was built with different frontend Keycloak settings, the frontend assets in the new archive reflect those settings. The release archive from the workflow uses the default `VITE_KEYCLOAK_*` values described under **Keycloak**.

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
| Startup fails with `NoSuchFileException` for `server-keystore.p12` | `TLS_KEYSTORE_PATH` must point to a readable PKCS12 key store, even when HTTPS is disabled |
| Browser redirects to `http://localhost:8180` | The frontend was built with the default `VITE_KEYCLOAK_*` values; rebuild it with the production Keycloak settings |
| Login fails or API returns `401` | `KEYCLOAK_SERVER_URL`, `KEYCLOAK_REALM_NAME`, client IDs, client secret, and that the backend can reach Keycloak |
| Authenticated user gets `403` | The user's Keycloak realm roles; the backend reads `realm_access/roles` |
| TLS handshake fails | Absolute `TLS_KEYSTORE_PATH`, `TLS_KEYSTORE_PASSWORD`, PKCS12 format, and that the client supports TLSv1.3 |
| Uploads fail with `413` | The 200 MB body limit and the reverse proxy's upload limit |
| Port already in use | `HTTP_PORT` and `HTTPS_PORT` |
| Mail is not sent | `MAIL_MOCK=false` and the `QUARKUS_MAILER_*` settings |
| Mailbox polling does not run | `MAILBOX_ENABLED=true` and the `MAILBOX_*` settings |
