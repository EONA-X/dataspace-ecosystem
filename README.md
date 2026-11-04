# Dataspace Ecosystem

![Latest Release]()
![Contributors]()

## 1. Overview

The Dataspace Ecosystem enables interoperable, policy-governed, and auditable data exchange across organizational boundaries. It aligns with emerging dataspace standards (e.g. [GAIA-X](https://gaia-x.eu/) / IDS concepts) and leverages
the [Eclipse EDC components](https://github.com/eclipse-edc) to build this ecosystem securely, using concepts like contracts, policies and verifiable credentials. This project is currently being developed by [Eona-X](https://eona-x.eu). 

### 1.1. History

This project originated as a fork of [Dataspace_Ecosystem](https://github.com/AmadeusITGroup/Dataspace_Ecosystem), a base created and open-sourced by Amadeus IT Group. The codebase was subsequently rebranded from Amadeus to Eona-X and has continued to be developed independently since.

## 2. Architecture

### 2.1. Components:

* **Control Plane:** Manages contract negotiations and policy evaluations
* **Data Plane:** Enables data transfers
* **Identity Hub:** Provides credential validation to authenticate participants in the ecosystem
* **Federated Catalog:** Provides info about all the available datasets
* **Federated Catalog Filter:** Returns, for one participant, only the catalog offers that participant's VCs satisfy
  (see [catalog discovery filter flow](docs/credentials/flows/catalog-discovery-filter.md))
* **Issuer Service:** Provides VC credentials for the participants to authenticate in the ecosystem
* **Telemetry Agent:** Collects contract/data transfers information from the participants connectors relevant for the billing system
* **Telemetry Service:** Issues signed JWTs (`JwtTelemetryServiceCredentialFactory`) that telemetry agents use to
  authenticate to the Kafka proxy
* **Telemetry Storage:** Stores telemetry events used for the billing system
* **Telemetry CSV Manager:** Generates billing reports from stored telemetry (`/billing-reports` API)
* **Kafka Proxy Kubernetes Manager:** Deploys and manages Kafka proxy instances for EDRs stored in HashiCorp Vault
  (see [its README](core/kafka-proxy-k8s-manager-core/README.md))

## 3. Repository Structure

The repository is structured as follows:

```
.
├─ core/                # Default implementations
├─ docs/                # Additional documentation (see docs/README.md)
├─ extensions/          # Optional runtime features (providers, auth, connectors)
├─ externalLibs/        # Libraries used for building images
├─ gradle/              # Gradle Wrapper and version catalog (libs.versions.toml)
├─ launchers/           # Contains Dockerfiles to build images for the components
├─ plugins/             # Go plugins of the Kafka proxy (kafka-proxy-auth)
├─ resources/           # OpenAPI specs and Checkstyle configuration
├─ scripts/             # SQL migration scripts
├─ site/                # Documentation site generator (see site/README.md)
├─ spi/                 # Service Provider Interfaces (service contracts interfaces)
├─ system-tests/        # Cross-service integration tests
```

### 3.1 In-depth folder information

### Core

The core folder contains all the core logic with the default implementation.

For example, in the **telemetry-agent-core** folder, you will find:

- *TelemetryAgentCoreExtension*: Contains the core logic for this specific service.
- *TelemetryAgentDefaultExtension*: Provides the default `TelemetryPolicy` (an empty policy), marked
  ```@Provider(isDefault = true)```.
  The idea is to have a general implementation that can be replaced by the "Extension" part, which will contain the
  actual implementation of specific functionalities.

The **telemetry-agent-core** also uses the *core/common/telemetry-record-store* module, which is shared with the
data plane (`launchers/data-plane/data-plane-base`). In its *TelemetryRecordStoreDefaultServicesExtension*, the
*inMemoryTelemetryRecordStore* method provides an *InMemoryTelemetryRecordStore* as the default implementation of the
*TelemetryRecordStore* interface, using ```@Provider(isDefault = true)```.

### Launchers

Through the Launcher, we can enhance this service with different implementations. The base implementation in the core
folder serves as the default. If we want to change an implementation, we can define it inside the launchers folder.

For example, in ```launchers/telemetry-agent/telemetry-agent-postgresql-hashicorpvault```, the *build.gradle.kts* file includes
```runtimeOnly(project(":extensions:common:store:sql:telemetry-store-sql"))```. This means that this implementation will
be loaded at runtime and will inject a different implementation. If we examine this code, we will see that
*telemetry-store-sql* provides an implementation for *TelemetryRecordStore*, replacing the default one.

### Extensions

The extensions folder is used to add the actual implementation of functionalities that will be injected at runtime.

### SPI (Service Provider Interface)

The SPI module contains interfaces and abstract classes that define the contracts for service providers. This allows for
the implementation of different service providers that can be plugged into the system.

### System Test

The System Test module includes integration tests that verify the interactions between different components of the
system. These tests ensure that the system works as a whole.

### 3.2 Documentation

Documentation layout, the domain README template and the navigation rules are described in
[docs/README.md](docs/README.md).

Domain READMEs (`planned` means the README does not exist yet and will be added by its domain task; `done` means it exists):

| Domain | README | Status |
|--------|--------|--------|
| Control plane | `extensions/control-plane/README.md` | planned |
| Data plane | `extensions/data-plane/README.md` | planned |
| Identity hub | `extensions/identity-hub/README.md` | done |
| Issuer service | `extensions/issuer-service/README.md` | done |
| Federated catalog | `extensions/federated-catalog/README.md` | planned |
| Agreements | `extensions/agreements/README.md` | planned |
| Telemetry | `docs/telemetry/README.md` | planned |
| Kafka proxy | `docs/kafka-proxy/README.md` | planned |
| Credentials | `docs/credentials/README.md` | done |
| Common (policies, migration, metrics) | `extensions/common/README.md` | done |

The exact list of ten domains is defined by epic #1138 (TODO: confirm).

## 4. Technology Stack

- Language: Java
- Build: Gradle (Kotlin DSL)
- Testing: JUnit

## 5. Prerequisites

* JDK 17 to build (Java toolchain default of the EDC build plugin); the container images run on Java 21
  (`eclipse-temurin:21` JRE base images in the launcher `Dockerfile`s)
* Docker/Podman build tool
* Go and `make`, only to build `plugins/kafka-proxy-auth`
* Rust (`cargo`), only to build the documentation site (`site/`)
* Kubectl and SSH access to a deployed dataspace, only for the end-to-end tests

## 6. Getting Started

The end-to-end tests run against a deployed dataspace (the Lourmel playground VM by default). Their prerequisites,
configuration and run command are in [system-tests/readme.md](system-tests/readme.md).

## 7. OpenAPI Specifications

Our extensions are integrated with an OpenAPI plugin that allows to generate the available OpenAPI specs with a specific gradle task. To inspect the available OpenAPI specs to generate we can execute the command:

```
./gradlew tasks --all | grep openapi
```

We can select one of the tasks available in the output of this command and simply run it. Example:

```
./gradlew extensions:agreements:retirement-evaluation-api:openapi 
```

In this example, the generated OpenApi spec will be placed in the folder ```extensions/agreements/retirement-evaluation-api/build/docs/openapi```

## 8. Container Images

Published to the GitHub Container Registry by
[`.github/workflows/publish-images.yml`](.github/workflows/publish-images.yml), so a
self-hosting participant can pull them without needing access to a private registry.

```
ghcr.io/eona-x/dataspace/control-plane-postgresql-hashicorpvault
ghcr.io/eona-x/dataspace/data-plane-postgresql-hashicorpvault
ghcr.io/eona-x/dataspace/identity-hub-postgresql-hashicorpvault
```

Those three are what a participant connector runs. A push to `main` publishes only them.
The authority-side images (federated catalog, catalog filter, issuer service) are published
on a release tag (`X.Y.Z`, which publishes every image), or on demand: run the workflow
manually with `scope: authority` or `scope: all`.

Tags: `latest` tracks the default branch, `<version>` is published for a release tag,
and every build is also tagged `sha-<short-sha>`. Images are built for `linux/amd64`
and `linux/arm64`, with SBOM and build provenance attached.

```
docker pull ghcr.io/eona-x/dataspace/control-plane-postgresql-hashicorpvault:latest
```

Building the same images locally is unchanged:

```
./gradlew :launchers:control-plane:control-plane-postgresql-hashicorpvault:dockerize
```

### 8.1 OpenTelemetry agent

The images embed the OpenTelemetry Java agent (v2.9.0). The root task `fetchOtelAgent` provides it once
for all modules, and each module's `downloadOtel` task copies it into its `build/` folder.

- If `externalLibs/opentelemetry-javaagent.jar` exists, it is used as is and nothing is downloaded.
  The jar is committed to the repository. When you change the agent version in `build.gradle.kts`,
  replace this jar too.
- Otherwise the agent is downloaded from GitHub (5 attempts, with timeouts) into `build/otel/`.

Build properties:

| Property | Effect |
|---|---|
| `-PotelAgentUrl=<url>` | Download the agent from another URL, e.g. an internal mirror |
| `-PotelForceDownload` | Ignore `externalLibs/` and the up-to-date check, and download the agent again |

## 9. Contributing

We welcome community feedback and engagement! Please read our [Contributing Guide](CONTRIBUTING.md) to understand our current contribution process and policies.

For guidelines on submitting and reviewing pull requests (when contributions are enabled), please refer to our [PR Etiquette Guide](PR_ETIQUETTE.md).

Also ensure your contributions align with our [Code of Conduct](CODE_OF_CONDUCT.md) and follow our [Code Style Guide](STYLE_GUIDE.md).

**Important**: Before using this code, please review our [Disclaimer](DISCLAIMER.md) regarding security validation and production deployment.

## 10. License

Distributed under the Apache 2.0 License.
See [LICENSE](LICENSE) for more information.

