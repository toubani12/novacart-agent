package ma.enset.nova;

import java.util.*;
import java.util.stream.IntStream;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.*;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.*;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration
class Fakes {
    @Bean(name={"google","router"}) Script model() { return new Script(); }

    static class Script implements ChatModel {
        final Queue<ChatResponse> responses = new ArrayDeque<>();
        final List<Prompt> prompts = new ArrayList<>();

        @Override public ChatOptions getOptions() { return ToolCallingChatOptions.builder().build(); }
        @Override public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            if (responses.isEmpty()) throw new AssertionError("Réponse simulée manquante");
            return responses.remove();
        }
        void tool(String name, String args) {
            var call = new AssistantMessage.ToolCall(UUID.randomUUID().toString(),"function",name,args);
            responses.add(new ChatResponse(List.of(new Generation(AssistantMessage.builder()
                .content("").toolCalls(List.of(call)).build()))));
        }
        void answer(String text) {
            responses.add(new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
        }
    }

    @Bean EmbeddingModel embeddings() {
        return new EmbeddingModel() {
            @Override public int dimensions() { return Models.SIZE; }
            float[] encode(String text) {
                float[] vector = new float[dimensions()];
                vector[0] = 0.1f; // Les thèmes distincts restent dans le seuil de similarité du test.
                String lower = text.toLowerCase(Locale.ROOT);
                vector[lower.contains("garantie") ? 1 : lower.contains("livraison") ? 2 : 3] = 1;
                return vector;
            }
            @Override public float[] embed(Document doc) { return encode(doc.getText()); }
            @Override public EmbeddingResponse call(EmbeddingRequest request) {
                var texts = request.getInstructions();
                return new EmbeddingResponse(IntStream.range(0,texts.size())
                    .mapToObj(i -> new Embedding(encode(texts.get(i)),i)).toList());
            }
        };
    }
}
