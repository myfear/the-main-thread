# Discover specialist tools on a Quarkus MCP server

Run a local shipment desk and use MCP Inspector to answer two questions about parcel `PKG-1042`. Its delivery status is one of the four tools you can call immediately. To find out who signed, you’ll search for a specialist operation, read its argument schema, and call it through `run_operation`. The [companion article in The Main Thread](https://www.the-main-thread.com/p/quarkus-mcp-tool-discovery) explains how to choose which tools to expose directly.

## Start the shipment desk and Inspector

1. With JDK 25, start Quarkus from this directory. The included Maven wrapper downloads the build dependencies on first use. The example uses Quarkus 3.40.1.2 and Quarkiverse MCP Server 2.1.0, with sample records in memory.

   ```sh
   ./mvnw quarkus:dev
   ```

2. In a second terminal, start [MCP Inspector](https://modelcontextprotocol.io/docs/2026-07-28/tools/inspector) with Node.js and npx. The [2.17.0 release](https://github.com/modelcontextprotocol/inspector/releases/tag/2.17.0) supports Node 22.23.4 or newer in 22.x, 24.22.1 or newer in 24.x, or 26.12.1 and later. The first launch downloads Inspector.

   ```sh
   npx -y @modelcontextprotocol/inspector@2.17.0 --server-url http://127.0.0.1:8080/mcp --transport http --protocol-era modern
   ```

   Open the local Inspector URL printed in the terminal. The `--server-url` is the Quarkus endpoint Inspector calls. The `modern` option selects MCP `2026-07-28`. If port 8080 is occupied, start Quarkus with `./mvnw quarkus:dev -Dquarkus.http.port=8082` and change the port in `--server-url` to match.

## Follow one parcel

1. On **Servers**, click the connection switch on the HTTP server card. Once it shows **Connected**, open **Tools**. Inspector fetches `tools/list` and shows `depot_hours`, `run_operation`, `search_operations`, and `shipment_status`.

2. Select `shipment_status`, enter `PKG-1042` in **trackingId**, and click **Execute Tool**. Expect `Delivered to the receiving desk.`

3. Select `search_operations`, enter `proof of delivery` in **query**, and click **Execute Tool**. Under **Results**, open **Structured Output**. The single match is `delivery_proof`. Its `inputSchema` requires a nonempty string named `trackingId`. The search box above the tools list only filters the four visible tools. Calling `search_operations` searches the desk’s specialist catalog.

4. Select `run_operation`, turn on **Edit as JSON**, and paste these tool arguments into **Arguments JSON**. Click **Execute Tool**.

   ```json
   {
     "name": "delivery_proof",
     "arguments": {"trackingId": "PKG-1042"}
   }
   ```

   Expect `Signed for at the receiving desk by J. Weber.` The selected MCP tool is `run_operation`. The `name` inside the JSON tells it which specialist operation to run. The four names under **Tools** stay the same.

5. Change the tracking ID in that JSON to the number `1042` and execute again. The tool returns `Supply exactly one nonempty string named trackingId.` Open **Protocol** to see the `tools/call` request and the corresponding result, including `isError`. **Network** shows the HTTP headers if you want to inspect the transport.

You can also try `depot_hours` with depot `BER`, or run `search_operations` with `who signed` to see an empty `matches` array. The other specialist operations are `temperature_history` and `customs_hold` for `PKG-1042`, and `depot_cutoff` for `BER`. To change a description or add a record, edit [OperationCatalog.java](src/main/java/com/themainthread/mcp/OperationCatalog.java). The four MCP entry points are in [DepotTools.java](src/main/java/com/themainthread/mcp/DepotTools.java).

## Verify the companion

Stop Inspector and Quarkus with Ctrl+C in their respective terminals. To run the four HTTP protocol tests, package the server, and repeat the tests against the packaged application, use the Maven wrapper.

```sh
./mvnw verify -DskipITs=false
```

The tests cover the common lookups, search ranking and limits, invocation, error handling, and catalog stability. To run the packaged server afterward, use `java -jar target/quarkus-app/quarkus-run.jar`.
