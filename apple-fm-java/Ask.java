//JAVA 25
//DEPS dev.langchain4j:langchain4j-open-ai:1.20.0
//DEPS org.slf4j:slf4j-nop:2.0.17

import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.openai.OpenAiChatModel;
import java.time.Duration;

public class Ask {
    public static void main(String[] args) {
        var model = OpenAiChatModel.builder()
                .baseUrl(System.getenv().getOrDefault("FM_BASE_URL", "http://127.0.0.1:1976/v1"))
                .apiKey("none")
                .modelName("system")
                .timeout(Duration.ofSeconds(60))
                .maxRetries(0)
                .build();
        String prompt = args.length == 0
                ? "Explain Java's JIT compiler in three short sentences."
                : String.join(" ", args);
        var response = model.chat(
                SystemMessage.from("Answer directly. Keep the explanation short."),
                UserMessage.from(prompt));
        System.out.println(response.aiMessage().text());
        System.out.println("Usage: " + response.tokenUsage());
        System.out.println("Finish: " + response.finishReason());
    }
}
