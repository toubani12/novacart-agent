package ma.enset.nova;

import java.time.Duration;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.*;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.ai.google.genai.text.*;
import org.springframework.ai.openai.*;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.core.retry.*;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
class Models {
    static final String LITE = "gemini-3.1-flash-lite", FLASH = "gemini-3.5-flash";
    static final int SIZE = 768;

    @Bean PgVectorStore vectors(JdbcTemplate db, EmbeddingModel embeddings) {
        return PgVectorStore.builder(db, embeddings).dimensions(SIZE)
            .indexType(PgVectorStore.PgIndexType.HNSW).initializeSchema(true).build();
    }

    @Configuration
    @Profile("!test")
    static class Providers {
        private final RetryTemplate once = new RetryTemplate(RetryPolicy.withMaxRetries(0));

        @Bean Client genAi(@Value("${GEMINI_API_KEY}") String key) {
            return Client.builder().apiKey(key).httpOptions(HttpOptions.builder().apiVersion("v1beta")
                .timeout(35000).retryOptions(HttpRetryOptions.builder().attempts(1)).build()).build();
        }

        @Bean GoogleGenAiChatModel google(Client client) {
            return GoogleGenAiChatModel.builder().genAiClient(client).retryTemplate(once)
                .options(GoogleGenAiChatOptions.builder().model(LITE).maxOutputTokens(2048).build()).build();
        }

        @Bean OpenAiChatModel router(@Value("${OPENROUTER_API_KEY}") String key,
                                     @Value("${nova.router}") String model) {
            if (!model.matches("[a-zA-Z0-9.-]+/[a-zA-Z0-9._-]+:free"))
                throw new IllegalStateException("Modèle OpenRouter gratuit explicite requis");
            return OpenAiChatModel.builder().options(OpenAiChatOptions.builder()
                .baseUrl("https://openrouter.ai/api/v1").apiKey(key).model(model)
                .timeout(Duration.ofSeconds(35)).maxRetries(0).maxTokens(2048).build()).build();
        }

        @Bean EmbeddingModel embeddings(Client client, @Value("${GEMINI_API_KEY}") String key) {
            var connection = GoogleGenAiEmbeddingConnectionDetails.builder().apiKey(key).genAiClient(client).build();
            var options = GoogleGenAiTextEmbeddingOptions.builder().model("gemini-embedding-001")
                .dimensions(SIZE).build();
            return new GoogleGenAiTextEmbeddingModel(connection, options, once);
        }
    }
}
