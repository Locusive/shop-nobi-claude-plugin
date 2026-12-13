//JAVA 17+
//DEPS io.modelcontextprotocol.sdk:mcp:2.2.0
//DESCRIPTION Inspect Shop Nobi MCP tool names and input schemas without calling tools or a model.

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public class ShopNobiToolInspector {
    static final URI PUBLIC_ENDPOINT = URI.create("https://api.nobi.ai/v1/shop/mcp");
    static final List<String> METADATA_METHOD_LIST = List.of("initialize", "notifications/initialized", "tools/list");

    public static void main(String[] commandArguments) {
        System.exit(runExample(commandArguments));
    }

    static int runExample(String[] commandArguments) {
        try {
            if (commandArguments.length == 0 || List.of(commandArguments).equals(List.of("--help"))) {
                System.out.println("Shop Nobi metadata inspector (Java 17+, no API key or model).\n"
                    + "Run: jbang ShopNobiToolInspector.java --live\n"
                    + "Lists tool names, descriptions and input schemas; never calls a product tool.\n"
                    + "Offline test only: --fixture http://127.0.0.1:PORT/v1/shop/mcp");
                return 0;
            }
            readCatalog(selectEndpoint(commandArguments));
            return 0;
        } catch (Exception readFailure) {
            System.err.println("Could not read MCP metadata (" + describeFailure(readFailure)
                + "). Check connectivity and server availability. No product tool was called.");
            return 1;
        }
    }

    static URI selectEndpoint(String[] commandArguments) {
        if (List.of(commandArguments).equals(List.of("--live"))) return PUBLIC_ENDPOINT;
        if (commandArguments.length == 2 && commandArguments[0].equals("--fixture")) {
            URI fixtureEndpoint = URI.create(commandArguments[1]);
            if (fixtureEndpoint.getScheme().equals("http") && "127.0.0.1".equals(fixtureEndpoint.getHost())
                    && fixtureEndpoint.getPort() > 0 && fixtureEndpoint.getPort() <= 65535
                    && "/v1/shop/mcp".equals(fixtureEndpoint.getRawPath()) && fixtureEndpoint.getRawQuery() == null
                    && fixtureEndpoint.getRawFragment() == null && fixtureEndpoint.getRawUserInfo() == null) {
                return fixtureEndpoint;
            }
        }
        throw new IllegalArgumentException("Use --help, --live, or the exact loopback fixture URL");
    }

    static void readCatalog(URI endpoint) {
        var transport = HttpClientStreamableHttpTransport.builder(endpoint.getScheme() + "://" + endpoint.getRawAuthority())
            .endpoint(endpoint.getRawPath()).supportedProtocolVersions(List.of("2025-03-26"))
            .clientBuilder(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).followRedirects(HttpClient.Redirect.NEVER))
            .requestBuilder(HttpRequest.newBuilder().timeout(Duration.ofSeconds(6))
                .header("User-Agent", "ShopNobi-JBang-Metadata/1.0"))
            .connectTimeout(Duration.ofSeconds(3)).maxResponseSize(256 * 1024)
            .openConnectionOnStartup(false).resumableStreams(false)
            .addHttpRequestCustomizer((requestBuilder, httpMethod, requestUri, requestBody, transportContext) ->
                requireMetadataRequest(endpoint, requestUri, httpMethod, requestBody))
            .build();
        try (var client = McpClient.sync(transport).clientInfo(new McpSchema.Implementation("shop-nobi-jbang-metadata", "1.0"))
                .capabilities(McpSchema.ClientCapabilities.builder().build()).enableCallToolSchemaCaching(false)
                .initializationTimeout(Duration.ofSeconds(6)).requestTimeout(Duration.ofSeconds(6)).build()) {
            var initialization = client.initialize();
            if (!"2025-03-26".equals(initialization.protocolVersion()) || initialization.capabilities().tools() == null)
                throw new IllegalStateException("Server did not negotiate the expected tool-metadata capability");
            var catalog = client.listTools();
            if (catalog.nextCursor() != null) throw new IllegalStateException("Catalog has another page; this example stops after one");
            for (var catalogTool : catalog.tools()) {
                System.out.println(cleanText(catalogTool.name()));
                System.out.println("  " + cleanText(catalogTool.description()));
                System.out.println("  inputSchema: " + cleanText(catalogTool.inputSchema().toString()));
            }
            System.out.println("Read " + catalog.tools().size() + " tool schemas. Product tools called: 0. Model calls: 0.");
        }
    }

    static void requireMetadataRequest(URI endpoint, URI requestUri, String httpMethod, String requestBody) {
        if (!endpoint.equals(requestUri)) throw new IllegalArgumentException("Unexpected metadata destination");
        if (httpMethod.equals("DELETE") && requestBody == null) return; // Standard session cleanup, never a tool invocation.
        if (!httpMethod.equals("POST") || requestBody == null || requestBody.length() > 16384)
            throw new IllegalArgumentException("Only bounded MCP metadata POSTs and session cleanup are supported");
        try {
            Map<?, ?> requestPacket = McpJsonDefaults.getMapper().readValue(requestBody, Map.class);
            if (!METADATA_METHOD_LIST.contains(requestPacket.get("method")))
                throw new IllegalArgumentException("Tool calls, sampling and other methods are not supported");
        } catch (java.io.IOException invalidPacket) {
            throw new IllegalArgumentException("Invalid metadata envelope", invalidPacket);
        }
    }

    static String describeFailure(Throwable readFailure) {
        var failureTypes = new java.util.StringJoiner(" -> ");
        Throwable currentFailure = readFailure;
        for (int causeIndex = 0; currentFailure != null && causeIndex < 5; causeIndex++) {
            failureTypes.add(currentFailure.getClass().getSimpleName());
            if (currentFailure == currentFailure.getCause()) break;
            currentFailure = currentFailure.getCause();
        }
        return failureTypes.toString();
    }

    static String cleanText(String untrustedText) {
        if (untrustedText == null) return "(not supplied)";
        String safeText = untrustedText.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ");
        return safeText.length() > 1800 ? safeText.substring(0, 1800) + "…" : safeText;
    }
}
