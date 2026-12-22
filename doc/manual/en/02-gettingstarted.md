\newpage

# Getting started

This chapter describes how to prepare a local development setup for [**billetsys**](https://github.com/mnemosyne-systems/billetsys) using PostgreSQL and how to start the application in development mode. For a production installation from a release archive, see the **Installing** chapter.

![Application after startup](images/02-gettingstarted.png){ width=100% }

## Requirements

Before you begin, make sure the following tools are available:

* [Java](https://openjdk.org/) 25
* [Maven](https://maven.apache.org/)
* [Node.js](https://nodejs.org/) 24 and npm
* [Python](https://www.python.org/) 3
* make
* [Git](https://git-scm.com/)
* [Podman](https://podman.io/) or [Docker](https://www.docker.com/), with compose (`podman-compose`, `podman compose` or `docker compose`)
* [pandoc](https://pandoc.org/) with the [Eisvogel](https://github.com/Wandmalfarbe/pandoc-latex-template) template and xelatex, to build the manual

## Get the source code

Clone the repository and enter the project directory:

```sh
git clone https://github.com/mnemosyne-systems/billetsys.git
cd billetsys
```

## Configure

Copy the example environment file:

```sh
cp .env.example .env
```

In development `.env` is optional: without it outgoing email is mocked and CAPTCHA is off. Fill it in to test CAPTCHA or real SMTP delivery.

## Start billetsys

Billetsys stores its data in PostgreSQL and signs users in through Keycloak. Start everything:

```sh
make full
```

This starts PostgreSQL 19, Keycloak, CAP and Valkey with `podman-compose`, `podman compose` or `docker compose`, runs the checks and tests, builds the manual when pandoc is installed, and starts billetsys at <http://localhost:5173>.

Keycloak runs at <http://localhost:8180> with the `billetsys` realm, which is generated from `contrib/keycloak/keycloak-realm.template.json` and `contrib/keycloak/.env-keycloak`.

PostgreSQL listens on `127.0.0.1:5432` with database, user and password `ticketdb`. Only `DB_HOST` and `DB_PORT` can be changed, through environment variables.

On startup, billetsys connects to PostgreSQL, updates the schema, and loads bootstrap data. The backend listens on `http://localhost:8080` and `https://localhost:8443`.

Run `make platform-stop` to stop the containers and keep their data, or `make reset` to stop them and delete the PostgreSQL and Valkey data after asking for confirmation.

## First login

In development mode the following test accounts are created. The Keycloak realm that
`make platform-start` imports has the same accounts with their roles, so this setup is for
development only:

* User: `user1` / `user1`
* User: `user2` / `user2`
* User: `userb` / `userb`
* Superuser: `superuser1` / `superuser1`
* Superuser: `superuser2` / `superuser2`
* TAM: `tam1` / `tam1`
* TAM: `tam2` / `tam2`
* Support: `support1` / `support1`
* Support: `support2` / `support2`
* Admin: `admin` / `admin`

## Notes

In development mode, billetsys uses mocked outgoing email by default, which makes it easier to test notification flows without configuring a real mail server.
