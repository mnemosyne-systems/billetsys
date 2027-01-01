# billetsys: Modern Support Ticket Solution

[![License: EPL-2.0](https://img.shields.io/badge/License-EPL_2.0-red.svg)](https://www.eclipse.org/legal/epl-2.0/)
[![Latest release](https://img.shields.io/github/v/release/mnemosyne-systems/billetsys)](https://github.com/mnemosyne-systems/billetsys/releases)
[![GitHub stars](https://img.shields.io/github/stars/mnemosyne-systems/billetsys?style=social)](https://github.com/mnemosyne-systems/billetsys/stargazers)
[![Discussions](https://img.shields.io/github/discussions/mnemosyne-systems/billetsys)](https://github.com/mnemosyne-systems/billetsys/discussions)

<p align="center">
  <img src="doc/logo/logo.svg" alt="billetsys logo" width="256"/>
</p>

[English](https://github.com/mnemosyne-systems/billetsys/releases/latest/download/billetsys-en.pdf)

**billetsys** is a modern support ticket solution that aims to be easy for all
roles to navigate and get their work done quicker.

## Features

- Support ticket system with 5 roles (User, Superuser, TAM, Support, Admin)
- Keycloak Single Sign-On (SSO) authentication
- Branding
- Public and private messages
- Search across ticket numbers and messages
- Ticket cross-references and mentions
- Article cross-references and mentions
- Ticket shortcuts
- Email integration with per-user format preferences
- CSV ticket import
- Markdown editor with rich content support
- Light and dark mode
- Captcha support
- Session inactivity handling
- Transport Layer Security v1.3 (TLS) support

## Documentation

- [Developer guide](https://github.com/mnemosyne-systems/billetsys/blob/main/doc/DEVELOPERS.md)
- [Build and run guide](https://github.com/mnemosyne-systems/billetsys/blob/main/doc/BUILDING.md)
- [orangu assistance](doc/ORANGU.md)
- [Frontend guide](https://github.com/mnemosyne-systems/billetsys/blob/main/src/frontend/README.md)
- [Keycloak integration guide](https://github.com/mnemosyne-systems/billetsys/blob/main/contrib/keycloak/README.md)

See the [releases page](https://github.com/mnemosyne-systems/billetsys/releases)
for downloads and release notes.

## Technologies

**billetsys** is built with

- [Quarkus](https://quarkus.io/) on [Java 25](https://openjdk.org/) for the backend
- [Keycloak](https://www.keycloak.org/) for identity management and Single Sign-On (SSO)
- [PostgreSQL](https://www.postgresql.org) for storage
- [React](https://react.dev/) and [TypeScript](https://www.typescriptlang.org/)
  on the frontend, bundled with [Vite](https://vitejs.dev/)
- [shadcn/ui](https://ui.shadcn.com/) components with [Tailwind CSS](https://tailwindcss.com/)
- [Red Hat Text](https://github.com/RedHatOfficial/RedHatFont) as the default typeface
- [Maven](https://maven.apache.org/) and [make](https://www.gnu.org/software/make/) for builds
- [Node.js and npm](https://nodejs.org/) for frontend dependencies

## Getting started

### Requirements

- [Java](https://openjdk.org/) 25
- [Maven](https://maven.apache.org/)
- [Node.js](https://nodejs.org/) 24 and npm
- [Python](https://www.python.org/) 3
- make
- [Git](https://git-scm.com/)
- [Podman](https://podman.io/) or [Docker](https://www.docker.com/), with compose
  (`podman-compose`, `podman compose` or `docker compose`)
- [pandoc](https://pandoc.org/) with the [Eisvogel](https://github.com/Wandmalfarbe/pandoc-latex-template)
  template and xelatex, to build the manual

### Start

Clone the repository:

```sh
git clone https://github.com/mnemosyne-systems/billetsys.git
cd billetsys
```

Copy the example environment file:

```sh
cp .env.example .env
```

In development `.env` is optional: without it outgoing email is mocked and CAPTCHA is off. Fill it
in to test CAPTCHA or real SMTP delivery.

Start everything:

```sh
make full
```

This starts PostgreSQL 19, Keycloak, CAP and Valkey with `podman-compose`, `podman compose` or
`docker compose`, runs the checks and tests, builds the manual when pandoc is installed, and starts
billetsys at <http://localhost:5173>.

To sign in from another machine, open `https://<address of this machine>:5443` there and accept the
self-signed certificate.

Keycloak runs at <http://localhost:8180> with the `billetsys` realm, which is generated from
`contrib/keycloak/keycloak-realm.template.json` and `contrib/keycloak/.env-keycloak`.

PostgreSQL listens on `127.0.0.1:5432` with database, user and password `ticketdb`. Only `DB_HOST`
and `DB_PORT` can be changed, through environment variables.

Run `make platform-stop` to stop the containers and keep their data, or `make reset` to stop them
and delete the PostgreSQL and Valkey data after asking for confirmation.

### Test accounts

In development mode (`billetsys.seed.sample-data=true`, the default for `%dev` and `%test`) the
following accounts are created. The Keycloak realm template
(`contrib/keycloak/keycloak-realm.template.json`) imports the same accounts with their roles, so it
is for development only; a production realm must not import these users.

- User: `user1` / `user1`
- User: `user2` / `user2`
- User: `userb` / `userb`
- Superuser: `superuser1` / `superuser1`
- Superuser: `superuser2` / `superuser2`
- TAM: `tam1` / `tam1`
- TAM: `tam2` / `tam2`
- Support: `support1` / `support1`
- Support: `support2` / `support2`
- Admin: `admin` / `admin`

## Sponsors

- [mnemosyne systems](https://www.mnemosyne-systems.ai/)

## Contributing

Contributions to **billetsys** are managed on [GitHub.com](https://github.com/mnemosyne-systems/billetsys/)

- [Ask a question](https://github.com/mnemosyne-systems/billetsys/discussions)
- [Raise an issue](https://github.com/mnemosyne-systems/billetsys/issues)
- [Feature request](https://github.com/mnemosyne-systems/billetsys/issues)
- [Code submission](https://github.com/mnemosyne-systems/billetsys/pulls)

Contributions are most welcome !

Please, consult our [Code of Conduct](https://github.com/mnemosyne-systems/billetsys/blob/main/CODE_OF_CONDUCT.md)
policies for interacting in our community.

Consider giving the project a [star](https://github.com/mnemosyne-systems/billetsys/stargazers)
on [GitHub](https://github.com/mnemosyne-systems/billetsys/) if you find it useful.

## License

[Eclipse Public License - v2.0](https://www.eclipse.org/legal/epl-2.0/)
