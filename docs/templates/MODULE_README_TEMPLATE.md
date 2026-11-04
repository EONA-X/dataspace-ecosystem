# <Module name>

> Rules for authors (delete this block in the final README):
>
> - Unknown means `TODO: confirm`, never invented.
> - Cite the source file for every configuration property. A module without `@Setting` says so.
> - A module README describes one Gradle module. Cross-module flows belong to the domain README.
> - Keep it short. A section longer than about 80 lines goes to its own section or a separate module README.
> - Every module README ends with a link to its domain README.
>
> See [docs/README.md](../README.md) for the layout and navigation rules.

## Purpose

What the module does, in one or two sentences, and what problem it solves.

## Usage

How a launcher uses it: Gradle dependency, extension class, services provided or injected, extension
points. Use the exact class names.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.example.property` | `TODO: confirm` | `TODO: confirm` | `path/to/Extension.java` |

Write "No `@Setting` in this module." when there is nothing to configure.

## Behavior

Optional. Rules, limits and non-obvious decisions a maintainer must know. Diagrams go here.

## Tests

Where the tests are and how to run them. Write "No tests." when there are none.

## References

- Domain README: `<link to the domain README>`
- Specifications, ADRs, upstream modules.
