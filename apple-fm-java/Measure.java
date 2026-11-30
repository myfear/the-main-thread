//JAVA 25
//DEPS dev.langchain4j:langchain4j-open-ai:1.20.0
//DEPS org.slf4j:slf4j-nop:2.0.17

import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class Measure {
    record Sample(double firstTextMs, double totalMs, Integer inputTokens,
                  Integer outputTokens, String finish, String text) {
        double tokensPerSecond() {
            return outputTokens == null ? Double.NaN : outputTokens * 1000.0 / totalMs;
        }
    }

    public static void main(String[] args) throws Exception {
        String prompt = args.length == 0
                ? "Explain how Java's JIT compiler optimizes a frequently called method. Write about 100 words."
                : String.join(" ", args);
        var model = OpenAiStreamingChatModel.builder()
                .baseUrl(System.getenv().getOrDefault("FM_BASE_URL", "http://127.0.0.1:1976/v1"))
                .apiKey("none")
                .modelName("system")
                .temperature(0.0)
                .maxCompletionTokens(256)
                .timeout(Duration.ofSeconds(60))
                .customParameters(Map.of("stream_options", Map.of("include_usage", true)))
                .build();
        var request = ChatRequest.builder().messages(
                SystemMessage.from("Answer directly in plain text."), UserMessage.from(prompt)).build();
        System.out.println("Prompt: " + prompt);
        System.out.println("Requested: temperature=0, max_completion_tokens=256, include_usage=true");
        System.out.println("run,first_text_ms,total_ms,input_tokens,output_tokens,end_to_end_output_tps,finish");
        var subsequent = new ArrayList<Sample>();
        String firstAnswer = null;
        for (int run = 0; run < 6; run++) {
            Sample sample = measure(model, request);
            System.out.printf(Locale.ROOT, "%s,%s,%.2f,%s,%s,%s,%s%n",
                    run == 0 ? "first" : "repeat-" + run, number(sample.firstTextMs()), sample.totalMs(),
                    count(sample.inputTokens()), count(sample.outputTokens()), number(sample.tokensPerSecond()),
                    sample.finish());
            if (run == 0) {
                firstAnswer = sample.text();
            } else {
                subsequent.add(sample);
            }
        }
        System.out.printf(Locale.ROOT, "Repeat medians: first_text_ms=%s total_ms=%s end_to_end_output_tps=%s%n",
                number(median(subsequent.stream().mapToDouble(Sample::firstTextMs).toArray())),
                number(median(subsequent.stream().mapToDouble(Sample::totalMs).toArray())),
                number(median(subsequent.stream().mapToDouble(Sample::tokensPerSecond).toArray())));
        System.out.println("First response:\n" + firstAnswer);
    }

    static Sample measure(OpenAiStreamingChatModel model, ChatRequest request) throws Exception {
        var result = new CompletableFuture<Sample>();
        var firstText = new AtomicLong();
        long start = System.nanoTime();
        model.chat(request, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String text) {
                if (!text.isEmpty()) {
                    firstText.compareAndSet(0, System.nanoTime());
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                long end = System.nanoTime();
                var usage = response.tokenUsage();
                result.complete(new Sample(
                        firstText.get() == 0 ? Double.NaN : (firstText.get() - start) / 1_000_000.0,
                        (end - start) / 1_000_000.0,
                        usage == null ? null : usage.inputTokenCount(),
                        usage == null ? null : usage.outputTokenCount(),
                        String.valueOf(response.finishReason()), response.aiMessage().text()));
            }

            @Override
            public void onError(Throwable error) {
                result.completeExceptionally(error);
            }
        });
        return result.get(75, TimeUnit.SECONDS);
    }

    static double median(double[] values) {
        if (java.util.Arrays.stream(values).anyMatch(value -> !Double.isFinite(value))) {
            return Double.NaN;
        }
        java.util.Arrays.sort(values);
        return values[values.length / 2]; // Exactly five repeat samples.
    }

    static String count(Integer value) {
        return value == null ? "n/a" : value.toString();
    }

    static String number(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.2f", value) : "n/a";
    }
}
