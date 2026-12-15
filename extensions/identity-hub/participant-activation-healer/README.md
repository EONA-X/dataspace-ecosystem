# Participant Activation Healer

## Purpose

Workaround for an upstream race: re-activates a participant context left in `CREATED` state after creation.

## Usage

`ParticipantActivationHealerExtension` (extension name `Participant Activation Healer Extension`, registered through
`META-INF/services`) injects `EventRouter` and `ParticipantContextService`. At `initialize` it registers a
`ParticipantActivationHealer` for `ParticipantContextCreated` events; at `shutdown` it calls `healer.stop()`. It is on
the runtime classpath through
[`identity-hub-base`](../../../launchers/identity-hub/identity-hub-base/README.md).

## Configuration

No `@Setting` in this module. The retry delays (3, 8, 20 and 45 s) are constants in `ParticipantActivationHealer`.

## Behavior

For a `ParticipantContextCreated` event whose manifest is active, the healer checks the context state with delays of
3, 8, 20 and 45 s between checks, so at about 3, 11, 31 and 76 s after the event. A new check is scheduled only while
the state is still `CREATED`.

- State still `CREATED`: it activates the context and reschedules a check.
- State `ACTIVATED` or `DEACTIVATED`: left alone.
- Inactive manifest: nothing is checked.
- `getParticipantContext` fails: no exception, no retry.
- After four attempts the healer logs a severe message and gives up.

Why (`ParticipantContextEventCoordinator` unchanged in 0.18.1, checked at tag `v0.18.1`, eona-x/backlog#1470): the upstream IdentityHub 0.15.x adds the key pair before activation, and DID publication on `KeyPairAdded` fails
while the context is `CREATED` (see the
[EDC 0.15 upgrade guide](../../../docs/devlog/2026-09-11-edc-0.15-upgrade-guide.md)). Upstream, `DidDocumentServiceImpl.publish` refuses to publish unless the context state is `ACTIVATED`,
and the `ParticipantContextEventCoordinator` only activates the context after storing the key pairs.

Source: `src/main/java/org/eclipse/dse/identityhub/activation/ParticipantActivationHealer.java`.

## Tests

`ParticipantActivationHealerTest` (`src/test/java/org/eclipse/dse/identityhub/activation/`). Run:
`./gradlew :extensions:identity-hub:participant-activation-healer:test`.

## References

- Domain README: [Identity Hub](../README.md)
- [EDC 0.15 upgrade guide](../../../docs/devlog/2026-09-11-edc-0.15-upgrade-guide.md)
