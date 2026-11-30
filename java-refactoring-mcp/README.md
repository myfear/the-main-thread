# Java refactoring with Dukehoff MCP

Rename one overloaded Java method in a Quarkus shipping quote service. The lab starts with nine passing tests. A symbol rename leaves a reflective lookup pointing at the old method, so one test fails until you fix the string.

Article: [Your Java Agent Needs a Workflow for Its MCP Tools](https://www.the-main-thread.com/p/java-refactoring-dukehoff-mcp).

## Requirements

- JDK 21, Git, and `curl`. The project includes the Maven Wrapper and uses Quarkus 3.40.1.2.
- To run the semantic rename, use Codex CLI and [Dukehoff MCP for Java 0.9.7](https://github.com/dukehoff-gmbh/dukehoff-mcp/releases/tag/v0.9.7). The shell installation below also uses `tar` and `shasum` on macOS or Linux. The included patch lets you reproduce the failure without an MCP server.

## Run the baseline

Start from a clean checkout in the `java-refactoring-mcp` directory.

```sh
java -version
./mvnw test
```

All nine tests pass. `ShippingQuoteService` declares `quote(Shipment)` and `quote(Shipment, boolean)`. The rename targets the one-argument service method. `AuditFormatter` and `ReflectiveQuoteAdapter` each have their own `quote(Shipment)` methods.

## Apply the symbol rename

Choose the MCP path to perform the rename with Codex, or apply the patch to reproduce its result.

### Use Dukehoff and Codex

1. Download and verify the release. The subshell keeps your current directory at the companion root.

   ```sh
   (
     set -e
     mkdir -p "$HOME/tools"
     cd "$HOME/tools"
     curl -fLO https://github.com/dukehoff-gmbh/dukehoff-mcp/releases/download/v0.9.7/dukehoff-mcp-0.9.7.tar.gz
     curl -fLO https://github.com/dukehoff-gmbh/dukehoff-mcp/releases/download/v0.9.7/SHA256SUMS
     shasum -a 256 -c SHA256SUMS --ignore-missing
     tar -xzf dukehoff-mcp-0.9.7.tar.gz
   )
   ```

2. Check the project workspace and print the Codex configuration from the companion directory.

   ```sh
   "$HOME/tools/dukehoffmcp/bin/dukehoff-mcp" --check "$PWD"
   "$HOME/tools/dukehoffmcp/bin/dukehoff-mcp" --config codex
   ```

3. Copy the generated `[mcp_servers.java]` entry into your Codex `config.toml`, normally `~/.codex/config.toml`. Replace the entry if you already have one. Keep the absolute command path and `startup_timeout_sec = 120`. Start a fresh Codex session from the companion directory.
4. Paste the prompt. If the workspace is still indexing, use `workspace_status` and retry when the workspace is ready.

   ```text
   Use the Dukehoff Java MCP server. Call outline on
   org.acme.shipping.ShippingQuoteService and find_usages with group_by set
   to caller for org.acme.shipping.ShippingQuoteService#quote(org.acme.shipping.Shipment).

   Use rename to change only that one-argument method to estimate. Keep the
   two-argument quote overload, AuditFormatter.quote(Shipment), and the HTTP
   paths. Leave the reflective "quote" string in ReflectiveQuoteAdapter as it is.

   Show the diff and the reported string literals, then stop before running tests
   or making any other edits.
   ```

### Use the patch

From the companion directory, apply [the symbol-only rename patch](lab/rename.patch).

```sh
git apply --check --directory="$(git rev-parse --show-prefix)" lab/rename.patch &&
  git apply --directory="$(git rev-parse --show-prefix)" lab/rename.patch
```

## Verify the failure

Review the four changed files and run the suite with the old reflective lookup in place.

```sh
git diff --check -- src/main/java
git diff --stat -- src/main/java
./mvnw test
```

The suite compiles and fails one test. `ShippingResourceTest.legacyAdapterReturnsTheSameStandardQuote` receives HTTP 500. The log contains `NoSuchMethodException` for `ShippingQuoteService.quote(Shipment)`.

## Fix the lookup and run the packaged app

1. In `src/main/java/org/acme/shipping/ReflectiveQuoteAdapter.java`, change the first argument to `getMethod` from `"quote"` to `"estimate"`. Keep the adapter’s own method name.
2. Build and start the packaged application. All nine tests pass, and the app listens on port 8080.

   ```sh
   ./mvnw verify && java -jar target/quarkus-app/quarkus-run.jar
   ```

3. From another terminal, call the three endpoints.

   ```sh
   curl -fsS 'http://localhost:8080/shipping/quote?grams=750&zone=2'
   curl -fsS 'http://localhost:8080/shipping/quote/express?grams=750&zone=2'
   curl -fsS 'http://localhost:8080/shipping/quote/legacy?grams=750&zone=2'
   ```

   Each request returns HTTP 200. The standard and legacy services return `11.00` EUR, and express returns `18.00` EUR.

4. Check validation with an out-of-range weight. The response is HTTP 400 with a JSON error.

   ```sh
   curl -i 'http://localhost:8080/shipping/quote?grams=0&zone=2'
   ```

5. Stop the application with Ctrl+C. To replay the lab, start from a fresh copy of the checkout.
