//JAVA 17+
//DEPS io.modelcontextprotocol.sdk:mcp:2.2.0
//SOURCES ShopNobiToolInspector.java

import java.net.URI;
import java.util.List;

class MetadataRequestGuardCheck {
    public static void main(String[] commandArguments) {
        for (String rejectedMethod : List.of("tools/call", "sampling/createMessage", "resources/read", "prompts/get")) {
            rejectRequest(ShopNobiToolInspector.PUBLIC_ENDPOINT, "POST", "{\"method\":\"" + rejectedMethod + "\"}");
        }
        rejectRequest(URI.create("https://example.com/v1/shop/mcp"), "POST", "{\"method\":\"initialize\"}");
        rejectRequest(ShopNobiToolInspector.PUBLIC_ENDPOINT, "GET", null);
        rejectRequest(ShopNobiToolInspector.PUBLIC_ENDPOINT, "POST", "{invalid-json");
        if (ShopNobiToolInspector.cleanText("unsafe\u001b[31m\ntext").contains("\u001b")) throw new AssertionError("Control character survived");
        System.out.println("Passed 7 rejected-request cases and 1 control-character check; network calls: 0.");
    }

    static void rejectRequest(URI destination, String httpMethod, String requestBody) {
        try {
            ShopNobiToolInspector.requireMetadataRequest(ShopNobiToolInspector.PUBLIC_ENDPOINT, destination, httpMethod, requestBody);
        } catch (IllegalArgumentException expectedRejection) {
            return;
        }
        throw new AssertionError("Non-metadata request was allowed");
    }
}
