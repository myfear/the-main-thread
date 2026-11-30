# Apple Foundation Models from Java

Four small JBang scripts for Apple's `fm serve` endpoint. The model calls use
LangChain4j 1.20.0. `Inspect.java` only needs the JDK HTTP client.


## Start

Use a compatible Apple silicon Mac with macOS 27, Apple Intelligence enabled,
and the model available. Install [JBang](https://www.jbang.dev/download/).
The scripts request Java 25 through `//JAVA 25`; JBang resolves their pinned
dependencies on first use. Initial setup needs network access for downloads.

```bash
fm available
fm license --status
```

If the license has not been accepted, review it with `fm license --show`, then
run `sudo fm license` to review and accept it interactively if you agree.

In a terminal, keep the local server running:

```bash
fm serve --host 127.0.0.1 --port 1976
```

In a second terminal, from this repository's root:

```bash
cd apple-fm-java
jbang Inspect.java
jbang Ask.java
jbang Measure.java
jbang Checks.java
```

Press Ctrl+C in the server terminal when finished.

## Scripts

- `Inspect.java` prints Java/OS metadata and the health/model responses.
- `Ask.java` sends one non-streaming request and prints its text, usage, and finish
  reason. Pass a quoted prompt to replace the default.
- `Measure.java` sends six sequential streaming requests in one JVM. It prints the
  first request separately and the median of the following five. Pass a quoted
  prompt to replace the default. It prints `n/a` when token counts are missing.
- `Checks.java` runs three exact instruction checks and one bounded tool round
  trip. It exits with code 1 if any check fails or errors. Surrounding whitespace
  is ignored for answer comparisons; internal whitespace and case are exact.

`Checks.java` validates the tool name and its single `repository` argument before
generating an in-memory tag. It permits at most two model requests for the tool
check. It never interprets assistant text as executable code.

The measurement records client-observed time to first nonempty text and total
request duration. Throughput is reported output tokens divided by total seconds,
including time before the first text. It is not an isolated decoder speed.
The scripts do not score general answer quality or measure memory/power usage.

To choose another port, set the base URL in the client terminal:

```bash
export FM_BASE_URL=http://127.0.0.1:19761/v1
```

Run `fm serve` with the corresponding port. All model calls specify `system`;
`none` is a placeholder API key for the local endpoint.

