# Nodecode Cyber v1 Gradle Plugin (`ai.nodecode.cyber`)

Zero Data Retention AI security review, code auditing, and Java/Kotlin SDK integration for JVM projects, built on the official zero-dependency [`ai.nodecode:nodecode-java`](https://central.sonatype.com/artifact/ai.nodecode/nodecode-java) SDK and [Nodecode Cyber v1](https://nodecode.ai/cyber).

Maintained by [Foresight Labs](https://nodecode.ai/) (EU-based, architectural Zero Data Retention).

## Requirements

- Java 17 or newer
- Gradle 8.x or 9.x
- A Nodecode API key (`NODECODE_API_KEY`) for inference tasks (`nodecodeCheckConnection` works with or without an API key)

## Installation

Add the plugin from the Gradle Plugin Portal:

```kotlin
plugins {
    id("ai.nodecode.cyber") version "0.1.0"
}
```

Groovy DSL:

```groovy
plugins {
    id 'ai.nodecode.cyber' version '0.1.0'
}
```

## Configuration

Set `NODECODE_API_KEY` in your environment (or pass `-Pnodecode.apiKey=...`), then optionally configure the `nodecode` extension:

```kotlin
nodecode {
    model.set("nodecode-cyber-v1")          // default: nodecode-cyber-v1
    maxTokens.set(2048)                     // covers reasoning and final output
    failOnHighSeverity.set(false)           // set true to fail CI on [HIGH]/[CRITICAL]
    includeReasoning.set(false)             // include model reasoning in Markdown report
    autoAddSdkDependency.set(false)         // set true to add ai.nodecode:nodecode-java:0.1.0
    reviewFiles.from("src/main")            // defaults to src/main if omitted
}
```

## Tasks

### `nodecodeCheckConnection`

Checks connectivity to `https://api.nodecode.ai/v1/models` and lists hosted models (works without an API key):

```bash
./gradlew nodecodeCheckConnection
```

### `nodecodeSecurityReview`

Audits project source files with Cyber v1 and writes a structured Markdown report to `build/reports/nodecode/security-review.md`:

```bash
export NODECODE_API_KEY="sk-nc-..."
./gradlew nodecodeSecurityReview
```

To audit specific files only:

```bash
./gradlew nodecodeSecurityReview -Pnodecode.files=src/main/java/App.java,Dockerfile
```

### `nodecodeAsk`

Runs a one-shot prompt against Cyber v1 or Decide v1, optionally attaching source files:

```bash
./gradlew nodecodeAsk \
  -Pnodecode.prompt="Check this handler for SSRF and path traversal." \
  -Pnodecode.files=src/main/java/ProxyHandler.java \
  -Pnodecode.output=build/reports/nodecode/answer.md
```

## Safety and Privacy Defaults

- **Automatic secret exclusion:** Skips `.env*`, `*.pem`, `*.key`, `*.p12`, `*.pfx`, `*.jks`, `*.keystore`, `*.kdbx`, `gradle.properties`, `id_rsa*`, `id_ed25519*`, `.ssh/`, `.aws/`, binary files, and oversized files before building any prompt.
- **HTTPS enforcement:** Rejects non-HTTPS remote endpoints (plain `http://` is permitted strictly for loopback `127.0.0.1` / `localhost` / `::1` test servers).
- **Log redaction:** Redacts `sk-nc-*`, `nc_*`, and `Bearer` tokens from error messages, and marks `apiKey` as `@Internal` so keys are never written to Gradle build cache keys.
- **Configuration Cache ready:** Compatible with Gradle's Configuration Cache (`--configuration-cache`).

## Documentation and Links

- [Cyber v1 API and Java/Kotlin SDK docs](https://nodecode.ai/docs/cyber)
- [Nodecode CLI installation docs](https://nodecode.ai/docs/install)
- [Zero Data Retention architecture](https://nodecode.ai/zero-data-retention)
- [Nodecode Java SDK on Maven Central](https://central.sonatype.com/artifact/ai.nodecode/nodecode-java)

## Development

```bash
./gradlew check validatePlugins
```

## License

MIT License - Copyright (c) 2026 Foresight Labs. See [LICENSE](LICENSE).
