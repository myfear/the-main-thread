# AI writing detector experiment

Companion to [Can You Really Detect AI Writing? Let’s Build a Detector in Java with Quarkus and LangChain4j](https://www.the-main-thread.com/p/ai-writing-detector-quarkus-langchain4j-java).

Change a sentence break and compare the rules that match. Apache OpenNLP splits English sentences, Commons Math measures their length variation, and LangChain4j asks Ollama to embed your passage and two reference sentences. The rules cannot identify an author, measure the probability of AI use or detect a watermark.

## Run the experiment

Use JDK 25, Git and a POSIX shell. Run the commands in `ai-detector`. The wrapper downloads Maven 3.9.16. Maven resolves Quarkus 4.0.2.1, the Ollama extension 2.0.0, OpenNLP Tools 2.5.14 and the English sentence model 1.3.0. You don't need a separate model file for OpenNLP.

1. Check that `./mvnw --version` reports Java 25.
2. Start Podman and check `podman info`. On macOS, use `podman machine start` if the machine is stopped. Make the Podman API socket available to [Quarkus Dev Services](https://quarkus.io/guides/podman).
3. Start the application.

   ```sh
   ./mvnw quarkus:dev
   ```

   Dev Services checks for Ollama on port 11434 first. If it's already running, Quarkus reuses it. Otherwise the extension can start Ollama through Podman. Allow time for the container image and the [mxbai-embed-large:335m model](https://ollama.com/library/mxbai-embed-large:335m) on first use. Accept the model download if prompted. For an existing Ollama server, run `ollama pull mxbai-embed-large:335m` if `ollama list` doesn't show it.

4. Open [the form](http://localhost:8080/). Enter `I read the logs. Then I restarted Quarkus.` and select **Analyze text**. Expect two sentences of four words each and **Similar sentence lengths**. Try `I read the logs, then I restarted Quarkus.` next. The eight words now form one sentence, so the length rule no longer applies.

Use short English samples. The embedding model has a 512-token context and the application doesn't split long documents into chunks. The configured Ollama server receives the text. Use non-sensitive examples.

## Inspect the JSON

In another terminal, send the same passage to the application.

```sh
curl -fsS http://localhost:8080/api/detect \
  -H 'Content-Type: application/json' \
  -d '{"text":"I read the logs. Then I restarted Quarkus."}'
```

- `stats` counts tokens containing letters, ignoring case for the distinct word ratio and term list. `burstiness` is the sample standard deviation of words per sentence. For one sentence Commons Math returns zero and the form shows **One sentence**.
- `referenceGap` subtracts cosine similarity to the ocean sentence from similarity to the technology sentence. A positive value favors technology. Zero is a tie. The form rounds the value to three decimals.
- `matches` lists each rule that fired. The rules check for a deviation below three words across multiple sentences, a term such as “overall” and a positive gap. An empty list means no rule matched.

Missing or wordless text returns HTTP 400. If embeddings fail, the API returns HTTP 503. Check Ollama and its model, then retry. Stop dev mode with Ctrl+C.

## Test and run the packaged application

```sh
./mvnw verify
```

This runs the HTTP tests in Quarkus and again against the packaged application. A local HTTP stub checks the model ID and input order and supplies fixed vectors. The tests load the real OpenNLP model and require neither Podman nor a running Ollama server.

Dev Services doesn't start with the packaged application. Run Ollama on `localhost:11434` (start `ollama serve` in another terminal if needed), then run these commands.

```sh
ollama pull mxbai-embed-large:335m
java -jar target/quarkus-app/quarkus-run.jar
```

Keep the entire `target/quarkus-app` directory together. Repeat the form or API request above. Press Ctrl+C to stop the application and any server you started manually.
