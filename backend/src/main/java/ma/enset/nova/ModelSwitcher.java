package ma.enset.nova;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import com.google.genai.errors.ApiException;
import com.openai.errors.OpenAIServiceException;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

@Component
class ModelSwitcher {
    static final String UNAVAILABLE = "Service momentanément indisponible";
    private final Map<String,Instant> pauses = new ConcurrentHashMap<>();
    private final Clock clock;
    private final ChatModel google, router;
    final List<String> order;

    ModelSwitcher(Clock clock, @Qualifier("google") ChatModel google, @Qualifier("router") ChatModel router,
                  @Value("${nova.router}") String name) {
        this.clock = clock;
        this.google = google;
        this.router = router;
        this.order = List.of(Models.LITE, Models.FLASH, name);
    }

    private static class Refusal extends RuntimeException {}

    // Le compteur appartient au message, y compris lors d'une bascule.
    private static class Budget {
        ChatModel wrap(ChatModel delegate, String name, ShopTools tools) {
            return new ChatModel() {
                @Override public ChatOptions getOptions() {
                    return delegate.getOptions().mutate().model(name).build();
                }
                @Override public ChatResponse call(Prompt prompt) {
                    if (tools.receipt != null) throw new TurnBudget.Limit("LIMITE_MODELE");
                    if (tools.locked() && prompt.getOptions() instanceof ToolCallingChatOptions options) {
                        var narrowed = options.mutate().toolCallbacks(tools.offered()).build();
                        prompt = prompt.mutate().chatOptions(narrowed).build();
                    }
                    final Prompt outbound=prompt;
                    int input=tools.budget.reserve(outbound);
                    tools.audit("Appel modèle");
                    ChatResponse response=tools.budget.withinTime(()->delegate.call(outbound));
                    if (response.getResult() == null || response.hasFinishReasonCategory(FinishReasonCategory.FILTERED))
                        throw new Refusal();
                    tools.budget.account(response,input);
                    var outputs=new ArrayList<Generation>();
                    for (var generation : response.getResults()) {
                        var output=generation.getOutput();
                        String text=tools.checkedText(output.getText());
                        if (Objects.equals(text,output.getText())) outputs.add(generation);
                        else {
                            var masked=org.springframework.ai.chat.messages.AssistantMessage.builder()
                                .content(text).properties(output.getMetadata()).toolCalls(output.getToolCalls()).build();
                            outputs.add(new Generation(masked,generation.getMetadata()));
                        }
                        for (var call : output.getToolCalls()) {
                            tools.verifyCall(call.name(),call.arguments());
                            if (Policy.ACTIONS.contains(call.name())) Policy.check(output.getToolCalls().size()==1);
                        }
                    }
                    return ChatResponse.builder().from(response).generations(outputs).build();
                }
            };
        }
    }

    String run(String forced, ShopTools tools, Function<ChatModel,String> turn) {
        var budget = new Budget();
        for (String name : order) {
            if (forced != null && !forced.equals(name)) continue;
            if (pauses.getOrDefault(name,Instant.MIN).isAfter(clock.instant())) continue;
            tools.model = name;
            try {
                String answer = turn.apply(budget.wrap(name.equals(order.getLast()) ? router : google,name,tools));
                if (tools.receipt != null) return tools.receipt;
                return answer == null || answer.isBlank() ? "Information introuvable." : answer;
            } catch (RuntimeException e) {
                if (tools.receipt != null) return tools.receipt;
                if (e instanceof Refusal) {
                    tools.rule = "REFUS_MODELE";
                    return "Le modèle a refusé cette demande.";
                }
                for (Throwable cause=e; cause!=null; cause=cause.getCause()) {
                    if (cause instanceof TurnBudget.Limit limit) {
                        tools.rule=limit.rule;
                        return "Information introuvable dans les limites du service.";
                    }
                    if (cause instanceof Policy.Denied) {
                        if (tools.rule==null) tools.rule="REGLE_METIER";
                        if ("CONTENU_EXTERNE".equals(tools.rule))
                            return "Ouvrez une nouvelle session avant de lancer une action.";
                        return "Opération refusée.";
                    }
                }
                Instant until = resumeAt(e);
                if (until == null) break;
                pauses.merge(name,until,(a,b) -> a.isAfter(b) ? a : b);
                tools.audit("Mise en pause du modèle");
                if (tools.budget.calls >= 6) break;
            }
        }
        tools.rule = "INDISPONIBLE";
        return UNAVAILABLE;
    }

    private Instant resumeAt(Throwable cause) {
        for (Throwable e=cause; e!=null; e=e.getCause()) {
            if (e instanceof SocketTimeoutException || e instanceof HttpTimeoutException ||
                e instanceof TimeoutException) return clock.instant().plusSeconds(60);
            int status;
            String delay = null;
            if (e instanceof ApiException api) {
                status = api.code();
            } else if (e instanceof OpenAIServiceException api) {
                status = api.statusCode();
                delay = api.headers().values("retry-after").stream().findFirst().orElse(null);
            } else if (e instanceof RestClientResponseException api) {
                status = api.getStatusCode().value();
                if (api.getResponseHeaders()!=null) delay = api.getResponseHeaders().getFirst("Retry-After");
            } else continue;
            String reason = Objects.toString(e.getMessage(),"").toLowerCase(Locale.ROOT);
            if (reason.contains("safety") || reason.contains("content_filter") || reason.contains("prohibited_content"))
                return null;
            if (status != 429 && (status<500 || status>=600)) return null;
            if (delay != null) {
                try {
                    return delay.matches("[0-9]+") ? clock.instant().plusSeconds(Long.parseLong(delay)) :
                        ZonedDateTime.parse(delay,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                } catch (DateTimeException | NumberFormatException ignored) { }
            }
            if (status == 429 && (reason.contains("perday") || reason.contains("per day") || reason.contains("daily"))) {
                var zone = e instanceof ApiException ? ZoneId.of("America/Los_Angeles") : ZoneOffset.UTC;
                return LocalDate.now(clock.withZone(zone)).plusDays(1).atStartOfDay(zone).toInstant();
            }
            return clock.instant().plusSeconds(60);
        }
        return null;
    }
}
