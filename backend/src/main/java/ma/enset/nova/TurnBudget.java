package ma.enset.nova;

import java.time.Duration;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;

/** Un budget partagé entre les fournisseurs et les itérations d'un tour. */
final class TurnBudget {
    private static final JTokkitTokenCountEstimator TOKENS=new JTokkitTokenCountEstimator();
    private static final int TOTAL=32768, OUTPUT=2048;
    private final long deadline;
    private int tools, tokens;
    int calls;

    TurnBudget() { this(Duration.ofSeconds(60)); }
    TurnBudget(Duration duration) { deadline=System.nanoTime()+duration.toNanos(); }

    static final class Limit extends RuntimeException {
        final String rule;
        Limit(String rule) { this.rule=rule; }
    }

    void checkTime() {
        if (deadline-System.nanoTime()<=0) throw new Limit("LIMITE_DUREE");
    }

    // Seuls les appels de lecture externes s'exécutent sur ce fil, jamais une opération métier.
    <T> T withinTime(Supplier<T> read) {
        checkTime();
        var task=new FutureTask<T>(read::get);
        Thread.startVirtualThread(task);
        try {
            return task.get(deadline-System.nanoTime(),TimeUnit.NANOSECONDS);
        } catch (TimeoutException ex) {
            throw new Limit("LIMITE_DUREE");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new Limit("INTERRUPTION");
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof RuntimeException cause) throw cause;
            if (ex.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException();
        } finally {
            task.cancel(true);
        }
    }

    int reserve(Prompt prompt) {
        checkTime();
        if (calls>=6) throw new Limit("LIMITE_MODELE");
        int input=0;
        for (var instruction:prompt.getInstructions()) input+=TOKENS.estimate(instruction.toString());
        if (prompt.getOptions() instanceof ToolCallingChatOptions options)
            for (var callback:options.getToolCallbacks()) input+=TOKENS.estimate(callback.getToolDefinition().toString());
        if (tokens+input+OUTPUT>TOTAL) throw new Limit("LIMITE_JETONS");
        calls++;
        tokens+=input+OUTPUT;
        return input;
    }

    void account(ChatResponse response,int input) {
        checkTime();
        int output=0;
        for (var generation:response.getResults()) {
            var message=generation.getOutput();
            if (message.getText()!=null) output+=TOKENS.estimate(message.getText());
            for (var call:message.getToolCalls()) {
                if (++tools>8) throw new Limit("LIMITE_OUTILS");
                output+=TOKENS.estimate(call.arguments());
            }
        }
        var usage=response.getMetadata().getUsage();
        var total=usage==null?null:usage.getTotalTokens();
        tokens+=Math.max(input+output,total==null?0:total)-input-OUTPUT;
        if (output>OUTPUT || tokens>TOTAL) throw new Limit("LIMITE_JETONS");
    }
}
