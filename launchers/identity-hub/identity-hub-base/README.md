# Identity Hub Base

## Purpose

Runtime dependency set of the identity hub, without persistence. Not published (`edcBuild { publish.set(false) }`) and
has no main class; it is consumed by the PostgreSQL launcher.

## Usage

`build.gradle.kts` adds at runtime:

- Repository modules: [`vc-revocation-patch`](../../../extensions/common/vc-revocation-patch/README.md),
  [`did-web-parser`](../../../extensions/identity-hub/did-web-parser/README.md),
  [`identity-hub-iatp`](../../../extensions/identity-hub/identity-hub-iatp/README.md),
  [`superuser-seed`](../../../extensions/identity-hub/superuser-seed/README.md),
  [`participant-activation-healer`](../../../extensions/identity-hub/participant-activation-healer/README.md) and
  [`custom-micrometer`](../../../extensions/common/metrics/custom-micrometer/README.md).
- `libs.edc.participant.context.config.core`: writable participant-context config store (in-memory default, replaced by the SQL store in the postgresql launcher). The read-only store
  of `participant-context-single-vault-seed` is not usable here, because the identity hub creates its participant through
  `ParticipantContextService.createParticipantContext()`, which saves a config (comment in `build.gradle.kts`).
- `libs.bundles.connector`, `libs.edc.identityhub.local.statuslist.publisher` and `libs.edc.identityhub.bom`, the latter
  without `identityhub-api-authentication` and `identityhub-api-authorization`.

## Configuration

No `@Setting` in this module. Runtime settings come from the included modules; see the
[domain README](../../../extensions/identity-hub/README.md).

## Tests

No tests.

## References

- Domain README: [Identity Hub](../../../extensions/identity-hub/README.md)
- Launcher with PostgreSQL: [identity-hub-postgresql-hashicorpvault](../identity-hub-postgresql-hashicorpvault/README.md)
