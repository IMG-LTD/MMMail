# MMMail v2 Mainline First-time Install Guide

**Version**: `v2.2.0-public`
**Date**: `2026-05-21`

## Current boundaries and prerequisites
- Public baseline: the scoped `v2.2.0-public` release; `main` may contain later deployment hardening commits.
- Default self-hosted runtime: `frontend-admin Web + single Spring Boot backend + MySQL / Redis`.
- The historical `frontend-v2` directory has been retired; old references are archival evidence only and it is not the product runtime entry.
- Standard mode may additionally enable `Nacos`, but this is not a promise of a production microservice mesh.
- Docker installs require `Docker` and `Docker Compose v2`; at least `4 CPU / 8 GB RAM` is recommended.
- Minimal mode default ports: `3001`, `8080`, `3306`, `6379`; standard mode additionally uses `8848`. If another local stack already owns a port, override `MMMAIL_*_HOST_PORT` explicitly in `.env`.
- Docker paths publish MySQL `3306` and Redis `6379` on the host by default; restrict host access with firewalls or security groups, and put Web/API traffic behind TLS and a reverse proxy before internet exposure.
- Support boundaries: `../release/v2-support-boundaries.md`; module maturity: `../open-source/module-maturity-matrix.md`.

## 1. Choose an install path
Choose one path before the first deployment:

| Path | When to use it | Runtime shape |
| --- | --- | --- |
| One-click install | You want scripts to validate the environment and start Compose | Minimal or standard mode |
| Docker manual install | You want to run Compose commands and inspect status/logs yourself | Minimal or standard mode |
| Kubernetes / Helm | You already operate a Kubernetes cluster and external MySQL / Redis | `helm/mmmail` chart, publishing only `backend` and `frontend-admin` |
| Bare-metal manual install | You do not use Docker, or you need existing hosts, databases, or frontend hosting | MySQL 8.4 + Redis 7.4 + Java backend + built frontend assets |
| Local experience / development | You contribute code, quickly try the frontend, or debug a local API | Vite dev server + local backend/dependencies |

Mode boundaries:
- Minimal mode: `MySQL + Redis + backend + frontend`, no Nacos; `.env` must keep `MMMAIL_NACOS_ENABLED=false`, and the Compose file is `docker-compose.minimal.yml`.
- Standard mode: includes `Nacos` in addition to the minimal stack; `.env` must set `MMMAIL_NACOS_ENABLED=true`, and the Compose file is the default `docker-compose.yml`.

All self-hosted paths should start from the environment template:
1. Copy the template: `cp .env.example .env`
2. Edit `.env` and replace at least these placeholders:
   - `MMMAIL_JWT_SECRET`, or set `MMMAIL_JWT_SECRET_FILE` to a mounted secret file inside the container
   - `SPRING_DATASOURCE_PASSWORD`
   - `SPRING_REDIS_PASSWORD`
   - `MYSQL_ROOT_PASSWORD`
   - `MMMAIL_BOOTSTRAP_ADMIN_TOKEN`, used for the first admin registration on a fresh database; use a 32+ character random value
   - Keep `MMMAIL_BILLING_PROVIDER=none` unless you explicitly integrate an external billing webhook; offline licenses use the built-in vendor public key by default
3. Standard mode also requires replacing:
   - `NACOS_USERNAME`
   - `NACOS_PASSWORD`
   - `NACOS_AUTH_TOKEN`
   - `NACOS_AUTH_IDENTITY_KEY`
   - `NACOS_AUTH_IDENTITY_VALUE`

The Helm path is documented in `docs/ops/helm.md`. It does not deploy MySQL / Redis, does not publish `frontend-v2`, and requires sensitive values to come from a Kubernetes Secret.
4. Keep `SPRING_SQL_INIT_MODE=never`; Flyway owns schema migrations.

Offline license notes:
- `MMMAIL_LICENSE_PUBLIC_KEY` is not required for Free-only first boot; production uses the built-in vendor trust root by default.
- Set `MMMAIL_LICENSE_ALLOW_LOCAL_PUBLIC_KEY_OVERRIDE=true` with `MMMAIL_LICENSE_PUBLIC_KEY` only for local smoke / dev signing tests.
- The license signing private key stays outside `.env`, Compose, Helm values, images and CI.
- The first admin registration must provide `MMMAIL_BOOTSTRAP_ADMIN_TOKEN`; after registration, MMMail creates the first owner organization for license upload context.

## 2. One-click install
The one-click scripts check the environment file, validate required variables, and call the matching Docker Compose file.

Linux / macOS:
- Minimal mode: `bash scripts/install.sh minimal`
- Standard mode: `bash scripts/install.sh standard`

Windows PowerShell:
- Minimal mode: `./scripts/install.ps1 minimal`
- Standard mode: `./scripts/install.ps1 standard`

Notes:
- If no mode is passed, the Bash and PowerShell scripts try to ask interactively first and fall back to minimal mode in non-interactive contexts. Automation should still pass `minimal` or `standard` explicitly.
- The default env file is `.env` in the repository root. To use another file, set `MMMAIL_ENV_FILE=/path/to/.env`; PowerShell can also use `-EnvFile path`.
- The scripts do not create production-grade secrets for you. If `.env` does not exist, they create it from `.env.example` and exit; replace placeholders before running again.
- Minimal mode requires `MMMAIL_NACOS_ENABLED=false`; standard mode requires `MMMAIL_NACOS_ENABLED=true`.

## 3. Docker manual install
### Minimal mode
Minimal mode is recommended for the first self-hosted validation. It starts only MySQL, Redis, the backend, and the frontend, without Nacos.

1. Check `.env`:
   - `MMMAIL_NACOS_ENABLED=false`
   - `VITE_SERVICE_BASE_URL=http://localhost:8080`
   - Required secrets and passwords have replaced placeholder values
   - `MMMAIL_BILLING_PROVIDER=none`
2. Start:
   - `docker compose --env-file .env -f docker-compose.minimal.yml up -d --build`
3. Check status:
   - `docker compose -f docker-compose.minimal.yml ps`
4. Inspect logs:
   - `docker compose -f docker-compose.minimal.yml logs -f backend`
   - `docker compose -f docker-compose.minimal.yml logs -f frontend`
5. Validate local login:
   - Open `http://127.0.0.1:3001`
   - Create the first account on the registration page and enter the `MMMAIL_BOOTSTRAP_ADMIN_TOKEN` from `.env`; on a fresh database, that account becomes the administrator and owns the first organization.
   - Fresh installs no longer create public known default accounts; demo data requires explicitly enabling the local dev seed.
6. Stop:
   - `docker compose -f docker-compose.minimal.yml down`

### Standard mode
Standard mode additionally includes Nacos in Compose. Use it when you need to validate the Nacos integration boundary.

1. Check `.env`:
   - `MMMAIL_NACOS_ENABLED=true`
   - `NACOS_USERNAME`, `NACOS_PASSWORD`, `NACOS_AUTH_TOKEN`, `NACOS_AUTH_IDENTITY_KEY`, and `NACOS_AUTH_IDENTITY_VALUE` have replaced placeholder values
   - Other required secrets and passwords have replaced placeholder values
   - `MMMAIL_BILLING_PROVIDER=none`, unless an external billing webhook has been integrated
2. Start:
   - `docker compose --env-file .env up -d --build`
3. Check status:
   - `docker compose ps`
4. Inspect logs:
   - `docker compose logs -f backend`
   - `docker compose logs -f frontend`
5. Stop:
   - `docker compose down`

You can run the runtime validator before starting:
- `./scripts/validate-runtime-env.sh .env`

If you need to remove volumes too, first confirm the data can be discarded:
- Minimal mode: `docker compose -f docker-compose.minimal.yml down -v`
- Standard mode: `docker compose down -v`

## 4. Bare-metal manual install
Use the bare-metal path when installing without Docker. These are high-level steps; your operations environment must add hardening, process supervision, reverse proxying, TLS, and backups.

1. Prepare dependencies:
   - MySQL `8.4`, with an `mmmail` database and application user.
   - Redis `7.4`, with a password and persistence enabled.
   - Java `21` and Maven.
   - Node.js / pnpm for building `frontend-admin`.
2. Prepare environment variables:
   - `cp .env.example .env`
   - Replace every `replace-with-*` placeholder.
   - Set `SPRING_DATASOURCE_URL` for the bare-metal MySQL instance.
   - Set `SPRING_REDIS_HOST`, `SPRING_REDIS_PORT`, and `SPRING_REDIS_PASSWORD` for the bare-metal Redis instance.
   - Without Nacos, set `MMMAIL_NACOS_ENABLED=false`; with Nacos, prepare Nacos and set `MMMAIL_NACOS_ENABLED=true`, `NACOS_SERVER_ADDR`, `NACOS_USERNAME`, `NACOS_PASSWORD`, `NACOS_AUTH_TOKEN`, `NACOS_AUTH_IDENTITY_KEY`, and `NACOS_AUTH_IDENTITY_VALUE`.
   - Keep `SPRING_SQL_INIT_MODE=never`; Flyway owns schema migrations.
3. Start the backend:
   - `bash scripts/start-backend-local.sh` and Maven commands do not automatically read the repository-root `.env`; export or load it in the current shell first, for example: `set -a; source .env; set +a`.
   - Use the local helper: `bash scripts/start-backend-local.sh`
   - Or run Maven Spring Boot from the `backend` directory: `mvn -pl mmmail-server -am -DskipTests spring-boot:run`
   - For production-like hosting, manage the Java process with systemd, supervisor, or equivalent platform tooling; systemd services should use `EnvironmentFile=/path/to/.env` or equivalent environment injection.
4. Build and serve the frontend:
   - `pnpm --dir frontend-admin install`
   - `VITE_SERVICE_BASE_URL=https://api.example.com pnpm --dir frontend-admin build`
   - Serve `frontend-admin/dist` through a static file server or reverse proxy.
   - Frontend commands do not automatically read the repository-root `.env`; set build-time `VITE_SERVICE_BASE_URL` through the shell environment or `frontend-admin/.env.production`.
5. Database migrations:
   - Check migration status: `./scripts/db-upgrade.sh .env info`
   - Run upgrades when needed: `./scripts/db-upgrade.sh .env upgrade`

## 5. Local experience / development
Local experience is for development, debugging, or quickly trying the frontend. The default product frontend dev port is `9527`; the Compose-hosted frontend port is `3001`.

Frontend dev server:
- `pnpm --dir frontend-admin install`
- Set `VITE_SERVICE_BASE_URL=http://localhost:8080` through the shell environment or `frontend-admin/.env.local`.
- `pnpm --dir frontend-admin dev`
- Default URL: `http://127.0.0.1:9527`

Local backend:
- Prepare MySQL, Redis, and `.env` first.
- `bash scripts/start-backend-local.sh` does not automatically read the repository-root `.env`; export or load variables before starting, for example: `set -a; source .env; set +a`.
- Start the backend: `bash scripts/start-backend-local.sh`
- Default backend health URL: `http://127.0.0.1:8080/actuator/health`

Local validation:
- `bash scripts/validate-local.sh`
- Frontend tests: `pnpm --dir frontend-admin test:v212`

## 6. Verification
After installing or starting, verify at least:
- Frontend: `http://127.0.0.1:3001`
- Backend health: `http://127.0.0.1:8080/actuator/health`
- System health API: `http://127.0.0.1:8080/api/v2/system/health`
- Migration info: `./scripts/db-upgrade.sh .env info`

Optional checks:
- Swagger UI: `http://127.0.0.1:8080/swagger-ui.html`
- OpenAPI: `http://127.0.0.1:8080/v3/api-docs`
- Settings UI: `http://127.0.0.1:3001/settings`

## 7. FAQ
- `validate-runtime-env.sh` fails:
  - Check whether `.env` still contains `replace-with-*` placeholders or is missing required variables.
- Minimal mode still asks for Nacos credentials:
  - Confirm `.env` has `MMMAIL_NACOS_ENABLED=false`, and use `docker-compose.minimal.yml` or `scripts/install.sh minimal` / `scripts/install.ps1 minimal`.
- Standard mode starts but the backend cannot connect to Nacos:
  - Confirm you are using the default `docker-compose.yml`, and set `MMMAIL_NACOS_ENABLED=true`, `NACOS_USERNAME`, `NACOS_PASSWORD`, `NACOS_AUTH_TOKEN`, `NACOS_AUTH_IDENTITY_KEY`, and `NACOS_AUTH_IDENTITY_VALUE`.
- The frontend opens but calls the wrong API:
  - Check `VITE_SERVICE_BASE_URL`, then rebuild the frontend image or restart the Vite dev server.
- The backend cannot connect to MySQL:
  - Check `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, and the MySQL listen address.
- Database schema is missing or inconsistent:
  - Do not enable Spring SQL initialization; keep `SPRING_SQL_INIT_MODE=never`, and use `./scripts/db-upgrade.sh .env info` to inspect Flyway status.
