# Documentation guide

This page defines where human documentation lives in `dataspace-ecosystem` and which rules every domain
documentation task follows.

## 1. Layout rules

- A domain README lives at `<layer>/<domain>/README.md` when the domain's main code sits under one directory
  (for example `extensions/identity-hub/README.md`). Otherwise it lives at `docs/<domain>/README.md`
  (for example `docs/telemetry/README.md`, `docs/kafka-proxy/README.md`).
- A long flow (about 80 lines or more) goes to `flows/<flow>.md` next to the domain README, only when the domain README
  lives under `docs/<domain>/`. A domain README in the code tree keeps its flows inline or in its module READMEs, so
  that no non-module folder sits beside the modules.
- A task-oriented guide (how to configure or operate something across modules) goes to `guides/<guide>.md` next to
  the domain README, only when the domain README lives under `docs/<domain>/` (for example
  `docs/telemetry/guides/configure-kafka-sasl-ssl.md`). The domain README links it.
- Every module README starts from [the module README template](templates/MODULE_README_TEMPLATE.md) (Purpose, Usage,
  Configuration, Tests, References; Behavior is optional). The domain README stays short and links the module
  READMEs; configuration properties live in the module README, not in the domain README.
- Module READMEs are linked from the domain README, never copied.
- Every domain README starts from [the domain README template](templates/DOMAIN_README_TEMPLATE.md)
  (Purpose, Architecture and modules, Configuration, Main flows, Operations, References).
- Unknown information is written `TODO: confirm`, never invented. Every configuration property cites its source file.

## 2. Structure of `docs/`

Documentation that is not tied to one module is filed by kind, never in a catch-all folder.

```
docs/
  README.md        this guide
  templates/       domain and module README templates (excluded from the site)
  <domain>/        domain README and its flows/, e.g. credentials/
  reference/       short lookup pages, e.g. odrl-cheat-sheet.md
  api/             API collections (Postman JSON)
  devlog/          dated investigation notes, e.g. 2026-09-11-edc-0.15-upgrade-guide.md
```

- File names are kebab-case and carry no date prefix (`README.md` excepted). Files in `devlog/` are the exception:
  they start with `YYYY-MM-DD-`, the date of the investigation.
- Other binary assets sit next to the domain that uses them. Non-Markdown files are not listed in `site/nav.toml`.
- Postmortems, raw upstream release notes and upstream git diffs do not live in this repository.
- At the next EDC bump, copy `devlog/2026-09-11-edc-0.15-upgrade-guide.md` to
  `devlog/<YYYY-MM-DD>-edc-0.X-upgrade-guide.md` and add it to `site/nav.toml`. `JwsTokenGenerationService.java`
  cites the 0.15 guide path in a comment.

## 3. Navigation rule

Any new tracked `.md` file must be added to `site/nav.toml` or to its `exclude` list (with a reason in a comment).
Before pushing, run:

```
cd site && cargo run -- --check
```

The check reads `git ls-files`, so stage new files first. It must pass.
