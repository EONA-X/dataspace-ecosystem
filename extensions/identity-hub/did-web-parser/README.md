# Did Web Parser

## Purpose

Replaces the upstream IdentityHub `DidWebParser` so that any `did:web` is resolved to the local participant id. Upstream
default (`DidWebParser.parse`) derives the DID from the request URL: `did:web:<url-encoded authority><path with ":" separators>`, after stripping a trailing `/`, `did.json` and `.well-known`. `DidWebController` of `local-did-publisher` uses it to find the DID served at a URL.

## Usage

`DidWebParserExtension` (extension name `Did Web Parser`, registered through `META-INF/services`) has a `@Provider`
method returning a `DidWebParser`. Its `parse(URI, Charset)` ignores the URL and returns the value of
`edc.participant.id`. It is part of the runtime classpath through
[`identity-hub-base`](../../../launchers/identity-hub/identity-hub-base/README.md)
(`runtimeOnly(project(":extensions:identity-hub:did-web-parser"))`).

## Configuration

No `@Setting` in this module. The extension reads `edc.participant.id` with `context.getSetting`, default
`ServiceExtensionContext.ANONYMOUS_PARTICIPANT`
(`src/main/java/org/eclipse/edc/dse/identityhub/DidWebParserExtension.java`).

## Behavior

The parser never inspects the URL: every `did:web` resolves to the same participant id, so a runtime with this module
serves one participant id.

## Tests

No tests.

## References

- Domain README: [Identity Hub](../README.md)
