# Building billetsys

The requirements, the first run, Keycloak, the development workflow, packaging and the Makefile
targets are described in the manual's **Building** chapter,
[doc/manual/en/73-building.md](manual/en/73-building.md).

See [EMAIL.md](EMAIL.md) for real SMTP delivery and [DEVELOPERS.md](DEVELOPERS.md) for running
PostgreSQL without compose.

## Git hooks

Installing the frontend dependencies also installs the Git hooks
(`prepare` script in `src/frontend/package.json`). If your hooks do not
fire, reinstall them with:

```bash
make setup
```

Hooks live in `.husky/` and run the same checks as CI so contributors
catch failures locally before pushing:

* `pre-commit` (full CI mirror): `lint-staged` for staged changes under
  `src/frontend/`, then `npm run check` (frontend tests + ESLint +
  type-check + Prettier) and `mvn -B test` (Java formatter check +
  backend tests).

Bypass the hook once with `git commit --no-verify` (CI will still run
the checks).

## Manual

`make docs` generates the English manual as HTML and PDF (Eisvogel) into `target/`:

- `target/billetsys-en.html`
- `target/billetsys-en.pdf`

If PDF generation fails with `Mismatched LaTeX support files detected`, refresh the XeLaTeX
format and rerun:

```bash
fmtutil-user --byfmt xelatex
```

If your TeX installation is managed system-wide and the user refresh does not help, rebuild the
system format instead with `sudo fmtutil-sys --byfmt xelatex`.
