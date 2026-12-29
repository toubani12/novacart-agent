package ma.enset.nova;

import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import static org.junit.jupiter.api.Assertions.*;

class ModelSwitcherTest {
    static final String FREE = "demo/test:free";
    static class Timer extends Clock {
        Instant now = Instant.parse("2026-12-28T10:00:00Z");
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now,zone); }
        void advance(long seconds) { now = now.plusSeconds(seconds); }
    }
    final Timer clock = new Timer();
    ShopTools tools = new ShopTools(null,null,"C1","CLIENT",null);
    final AtomicInteger calls = new AtomicInteger();

    private ChatResponse ok() {
        return new ChatResponse(List.of(new Generation(new AssistantMessage("OK"))));
    }
    private String run(ModelSwitcher s) {
        tools=new ShopTools(null,null,"C1","CLIENT",null);
        return s.run(null,tools,m->m.call(new Prompt("Bonjour")).getResult().getOutput().getText());
    }

    @Test void honorsRetryAfterAndRestoresPriority() {
        var headers = new HttpHeaders();
        headers.add("Retry-After","12");
        ChatModel model = p -> {
            if (calls.incrementAndGet()==1) throw new HttpClientErrorException(HttpStatus.TOO_MANY_REQUESTS,
                "Quota",headers,null,null);
            return ok();
        };
        var s = new ModelSwitcher(clock,model,model,FREE);
        assertEquals("OK",run(s));
        assertEquals(Models.FLASH,tools.model);
        clock.advance(11); run(s);
        assertEquals(Models.FLASH,tools.model);
        clock.advance(1); run(s);
        assertEquals(Models.LITE,tools.model);
    }

    @Test void unavailableProvidersDoNotLoop() {
        ChatModel failing = p -> {
            calls.incrementAndGet();
            throw new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE);
        };
        var s = new ModelSwitcher(clock,failing,failing,FREE);
        assertEquals(ModelSwitcher.UNAVAILABLE,run(s));
        assertEquals(ModelSwitcher.UNAVAILABLE,run(s));
        assertEquals(3,calls.get());
        clock.advance(60);
        run(s);
        assertEquals(6,calls.get());
    }

    @Test void timeoutFallsBackToFreeProvider() {
        ChatModel timeout = p -> {throw new RuntimeException(new java.net.SocketTimeoutException());};
        var s = new ModelSwitcher(clock,timeout,p->ok(),FREE);
        assertEquals("OK",run(s));
        assertEquals(FREE,tools.model);
    }

    @Test void safetyRefusalStops() {
        ChatModel filtered = p -> {
            calls.incrementAndGet();
            return new ChatResponse(List.of(new Generation(new AssistantMessage(""),
                ChatGenerationMetadata.builder().finishReason("SAFETY").build())));
        };
        run(new ModelSwitcher(clock,filtered,filtered,FREE));
        assertEquals(1,calls.get());
        assertEquals("REFUS_MODELE",tools.rule);
    }

    @Test void completedActionIsNeverReplayed() {
        ChatModel provider = p -> ok();
        var s = new ModelSwitcher(clock,provider,provider,FREE);
        String result = s.run(null,tools,m -> {
            calls.incrementAndGet();
            tools.receipt = "Enregistré";
            throw new HttpServerErrorException(HttpStatus.BAD_GATEWAY);
        });
        assertEquals("Enregistré",result);
        assertEquals(1,calls.get());
    }

    @Test void budgetIsSharedAcrossProviders() {
        ChatModel model = p -> {
            if (calls.incrementAndGet()==3) throw new HttpServerErrorException(HttpStatus.BAD_GATEWAY);
            return ok();
        };
        var s = new ModelSwitcher(clock,model,model,FREE);
        s.run(null,tools,m->{for (int i=0; i<7; i++) m.call(new Prompt("suite")); return "";});
        assertEquals(6,calls.get());
        assertEquals("LIMITE_MODELE",tools.rule);
    }
}
