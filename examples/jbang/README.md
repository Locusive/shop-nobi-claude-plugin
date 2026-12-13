# Inspect Shop Nobi tools with JBang

See what the public Shop Nobi MCP connector accepts before adding it to an app. This small Java example prints tool names, descriptions and input schemas. It does not find products or ask an AI model anything. It needs no API key.

This example is maintained by the Shop Nobi team. It provides the same model-free discovery step as the [Spring AI walkthrough](https://github.com/spring-projects/spring-ai/discussions/7617), packaged as a small JBang command.

## Run

Install [JBang](https://www.jbang.dev/download/) and use an up-to-date Java 17 or newer. The live check used Amazon Corretto 17.0.19 with JBang 0.145.0. JBang may download a suitable JDK if none is available. From this directory:

```sh
jbang ShopNobiToolInspector.java --help
jbang ShopNobiToolInspector.java --live
# The checked-in local catalog supplies the same command:
jbang shop-nobi-tools --live
```

Once these files are available in this public repository, you can also use its remote catalog without cloning:

```sh
jbang shop-nobi-tools@Locusive/shop-nobi-claude-plugin~examples/jbang --help
# Explicitly contact the public MCP endpoint to list metadata:
jbang shop-nobi-tools@Locusive/shop-nobi-claude-plugin~examples/jbang --live
```

Set `JAVA_HOME` to the current JDK you intend JBang to use. This machine's older Corretto 17.0.10 timed out on the public endpoint, while 17.0.19 passed with the same client. The exact underlying network/runtime cause was not established.

The first build downloads the pinned official MCP Java SDK `io.modelcontextprotocol.sdk:mcp:2.2.0` and its transitive dependencies from Maven repositories. It does not download a model. After dependencies are cached, `jbang --offline ShopNobiToolInspector.java --help` validates the local entry without repository or API traffic. `--offline` controls dependency resolution; `--live` still deliberately contacts the MCP server.

A successful live run lists the current schemas and ends with:

```text
Read 7 tool schemas. Product tools called: 0. Model calls: 0.
```

Seven was observed during development; the server may change its catalog. Names such as `search_products` are printed metadata, never executed. Listing schemas does not prove product availability, price freshness, search quality or a shopper visit.

## Boundaries and errors

No arguments and `--help` are offline. `--live` uses only `https://api.nobi.ai/v1/shop/mcp`; there is no arbitrary public endpoint, query argument, API key, model configuration or tool-execution option. The request customizer permits only `initialize`, `notifications/initialized` and `tools/list`, plus standard HTTP DELETE session cleanup. The current Shop Nobi endpoint responds 405 to cleanup because its session IDs are stateless; the [MCP transport specification](https://modelcontextprotocol.io/specification/2025-03-26/basic/transports#session-management) permits this. Ordinary server request/rejection logs still exist; the example adds no beacon, tagged shopper destination, analytics client or telemetry collector.

The client advertises no sampling, roots or elicitation capability. Redirects and stream resumption are disabled. Connection setup is limited to 3 seconds, initialization/individual RPC requests to 6 seconds, and a single response to 256 KiB. It reads one catalog page and stops if another cursor is returned. Remote metadata is untrusted display text; control characters are removed and long fields are shortened. Do not execute commands copied from a tool description. The JBang process itself is ordinary Java code, not a sandbox; review source and dependencies before running remote scripts.

Protocol, HTTP, missing-capability, oversized-response and timeout failures exit nonzero. The example prints the error type without dumping server bodies, session IDs or credentials. It performs no application retry or tool fallback; fix the cause before another explicit run. The official SDK manages transport lifecycle and may issue asynchronous session cleanup. The source targets this server's verified JSON/StreamableHTTP metadata behavior; it is not a general MCP client or agent.

`--fixture http://127.0.0.1:PORT/v1/shop/mcp` is reserved for the loopback tests. Other hosts, paths, credentials, query strings and fragments are rejected before connecting.

## Verify locally

Build once, then run the bounded protocol tests with cached dependencies:

```sh
jbang build ShopNobiToolInspector.java
jbang --offline MetadataRequestGuardCheck.java
python3 verify_example.py --jbang "$(command -v jbang)"
```

The tests create only ephemeral loopback servers and child JVMs. They verify JSON/SSE metadata exchange, session propagation, empty client capabilities, sanitized output, offline help/local alias, rejected endpoints, HTTP 429, malformed/oversized responses, missing tools capability and timeout. They do not contact Shop Nobi or invoke tools/models. Each owned subprocess has a 30 second test bound and each fixture server is closed.

## Catalog discovery and measurement

Official JBang [catalog documentation](https://raw.githubusercontent.com/jbangdev/jbang/main/docs/modules/ROOT/pages/publishing-app-catalogs.adoc) requires a reachable script/JAR/artifact and a public catalog to give other people a runnable remote alias. A catalog in a repository can expose `command@organization/repository`; a local file alone cannot. Scripts are supported, though the guide prefers released artifacts for versioned apps. The [local catalog lookup rules](https://raw.githubusercontent.com/jbangdev/jbang/main/docs/modules/ROOT/pages/alias_catalogs.adoc) explain why the checked-in alias works without changing a global catalog.

JBangHub [invites contributions](https://www.jbang.dev/learn/introducing-jbanghub/) but its curated default catalog is not every catalog; its [native check builds Java script references](https://github.com/jbanghub/jbang-catalog/blob/main/.github/test.sh). The [App Store generator](https://raw.githubusercontent.com/jbangdev/jbang.dev/main/.github/appstore.java) searches GitHub for `jbang-catalog.json` files and derives aliases, including catalog subdirectory paths. A [separate App Store workflow](https://github.com/jbangdev/jbang.dev/blob/main/.github/workflows/appstore-update.yml) refreshes discovery data. Hosting this catalog does not establish that either index includes it, or that anyone has seen or used it.

No executable usage telemetry is provided. GitHub views and genuine non-operator responses may be measurable; CLI runs, unlinked website visits and revenue remain unknown without supporting evidence. An operator's metadata check does not demonstrate shopper usage.
