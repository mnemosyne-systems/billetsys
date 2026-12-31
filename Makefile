#
# Eclipse Public License - v 2.0
#
# THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
# PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
# OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
#

.PHONY: all format clean run test native bundle docs docs-optional full frontend keycloak-realm cap-key platform-start platform-stop reset setup

all: clean format run

setup: frontend
	@npm --prefix src/frontend run prepare

frontend:
	@if [ ! -f src/frontend/node_modules/.package-lock.json ] || \
		[ src/frontend/package.json -nt src/frontend/node_modules/.package-lock.json ] || \
		[ src/frontend/package-lock.json -nt src/frontend/node_modules/.package-lock.json ]; then \
		npm --prefix src/frontend ci; \
	fi

format: frontend
	@npm --prefix src/frontend run fix -q
	@npm --prefix src/frontend run check -q

clean:
	@mvn clean

# An unanswered build analytics question takes the key presses, Ctrl+C included,
# from the dev console: https://github.com/quarkusio/quarkus/issues/59271
run:
	@mvn quarkus:dev -Dquarkus.analytics.disabled=true

test:
	@mvn test

native:
	@mvn -B -Pnative -DskipTests package

bundle: native
	@sh contrib/bundle.sh

docs:
	@mvn -Pmanual-docs generate-resources

# make full goes on to start the app when the manual cannot be built.
docs-optional:
	@$(MAKE) --no-print-directory docs || \
		echo "Skipped the manual: it needs pandoc with the Eisvogel template and xelatex (see doc/manual/en/73-building.md)."

# Compose creates a directory when the realm file is missing; remove it.
keycloak-realm:
	@if [ -d contrib/keycloak/keycloak-realm.json ]; then rmdir contrib/keycloak/keycloak-realm.json; fi
	@if [ ! -f contrib/keycloak/.env-keycloak ]; then \
		cp contrib/keycloak/.env-keycloak.example contrib/keycloak/.env-keycloak; \
	fi
	@if [ ! -f contrib/keycloak/keycloak-realm.json ] || \
		[ contrib/keycloak/.env-keycloak -nt contrib/keycloak/keycloak-realm.json ] || \
		[ contrib/keycloak/keycloak-realm.template.json -nt contrib/keycloak/keycloak-realm.json ]; then \
		python3 contrib/keycloak/generate_realm.py; \
	fi

cap-key:
	@if [ ! -f contrib/cap/.env-cap ]; then \
		key=$$(python3 -c 'import secrets; print(secrets.token_hex(32))') && [ $${#key} -ge 32 ] || exit 1; \
		mkdir -p contrib/cap; \
		(umask 077; printf 'CAP_ADMIN_KEY=%s\n' "$$key" > contrib/cap/.env-cap); \
	fi

# The one rule for platform-start, platform-stop and reset: podman-compose, else
# "podman compose" when it can reach Podman, else "docker compose" when it can
# reach Docker. Sets "compose" and "runtime", or exits successfully when none is
# reachable. "podman compose ls" can exit 0 when it failed, so the output is checked.
define select_runtime
if command -v podman-compose >/dev/null 2>&1; then compose=podman-compose; runtime=podman; \
elif command -v podman >/dev/null 2>&1 && podman compose ls --format json 2>/dev/null | grep -q '^\['; then compose="podman compose"; runtime=podman; \
elif command -v docker >/dev/null 2>&1 && docker compose ls --format json 2>/dev/null | grep -q '^\['; then compose="docker compose"; runtime=docker; \
else echo "No container runtime reachable (podman-compose, podman compose or docker compose). Skipping compose services."; exit 0; fi
endef

# The CAP key is exported because podman-compose before 1.0.6 has no --env-file.
platform-start: keycloak-realm cap-key
	@$(select_runtime); \
	echo "Starting the platform with $$compose."; \
	set -a; . ./contrib/cap/.env-cap; set +a; \
	$$compose up -d

# Removes the compose containers, pod and network that exist, quietly; with
# argument "volumes" the data volumes too. Sets "removed" when anything was removed.
define remove_platform
$(select_runtime); \
filter=label=com.docker.compose.project=billetsys; removed=; \
ids=$$($$runtime ps -aq --filter $$filter); \
rmopts=-f; if [ $$runtime = podman ]; then rmopts="-f --depend"; fi; \
if [ -n "$$ids" ]; then $$runtime stop -t 30 $$ids >/dev/null 2>&1; $$runtime rm $$rmopts $$ids >/dev/null && removed=1; fi; \
if [ $$runtime = podman ] && podman pod exists pod_billetsys; then podman pod rm -f pod_billetsys >/dev/null && removed=1; fi; \
ids=$$($$runtime network ls -q --filter $$filter); \
if [ -n "$$ids" ]; then $$runtime network rm $$ids >/dev/null && removed=1; fi; \
if [ "$(1)" = volumes ]; then \
	ids=$$($$runtime volume ls -q --filter $$filter); \
	if [ -n "$$ids" ]; then $$runtime volume rm $$ids >/dev/null && removed=1; fi; \
fi
endef

platform-stop:
	@$(call remove_platform); \
	if [ -n "$$removed" ]; then echo "Platform stopped ($$runtime)."; else echo "Platform is not running ($$runtime)."; fi

# Deletes the local PostgreSQL and Valkey data volumes, after confirmation.
reset:
	@printf 'This deletes the local PostgreSQL and Valkey data. Continue? [y/N] '; \
	read -r answer || answer=; \
	case "$$answer" in \
		[yY]|[yY][eE][sS]) ;; \
		*) echo "Aborted. Nothing was deleted."; exit 0 ;; \
	esac; \
	$(call remove_platform,volumes); \
	if [ -n "$$removed" ]; then echo "Local PostgreSQL and Valkey data deleted ($$runtime)."; else echo "Nothing to reset ($$runtime)."; fi

full: platform-start clean frontend format test docs-optional run
