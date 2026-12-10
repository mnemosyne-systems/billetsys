\newpage

# Getting started

This chapter describes how to prepare a local development setup for [**billetsys**](https://github.com/mnemosyne-systems/billetsys) using PostgreSQL and how to start the application in development mode.

![Application after startup](images/02-gettingstarted.png){ width=100% }

## Requirements

Before you begin, make sure the following tools are available:

* [Java](https://openjdk.org/) 25
* [Maven](https://maven.apache.org/)
* [Podman](https://podman.io/) with `podman-compose`, or [Docker](https://www.docker.com/) with `docker compose`
* [Git](https://git-scm.com/)

## Get the source code

Clone the repository and enter the project directory:

```sh
git clone https://github.com/mnemosyne-systems/billetsys.git
cd billetsys
```

## Start support services

Billetsys stores its data in PostgreSQL and signs users in through Keycloak. Start the support services before starting the application:

```sh
make platform-start
```

This detects whether you have Podman Compose or Docker Compose and starts the containers defined in `compose.yaml`. If neither is installed, the command is skipped with a warning.

PostgreSQL 19 listens on `localhost:5432` with a database named `ticketdb` and a user `ticketdb` with password `ticketdb`. These defaults can be changed through environment variables such as `DB_HOST` and `DB_PORT` if needed.

Run `make platform-stop` to stop the containers and keep their data, or `make reset` to stop them and delete the PostgreSQL and Valkey data after asking for confirmation.

## Start billetsys

Start the application in Quarkus development mode:

```sh
mvn clean quarkus:dev
```

On startup, billetsys will connect to PostgreSQL, update the schema, and load bootstrap data.

Open <http://localhost:5173>.

The backend listens on `http://localhost:8080` and `https://localhost:8443`.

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
