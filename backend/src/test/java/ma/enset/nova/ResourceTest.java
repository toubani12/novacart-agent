package ma.enset.nova;

import java.time.Duration;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.Prompt;
import static org.junit.jupiter.api.Assertions.*;

class ResourceTest {
    @Test void ratesAreIndependentAndReset() {
        var clock=new ModelSwitcherTest.Timer();
        var rates=new RequestAudit.Rates(clock);
        assertTrue(rates.allow("compte 1",1));
        assertFalse(rates.allow("compte 1",1));
        assertTrue(rates.allow("compte 2",1));
        clock.advance(60);
        assertTrue(rates.allow("compte 1",1));
    }

    @Test void refusalsUseFiveSlidingMinutesAndDoNotDuplicateAlerts() {
        var clock=new ModelSwitcherTest.Timer();
        var rates=new RequestAudit.Rates(clock);
        for (int i=0;i<9;i++) assertFalse(rates.refused("C1"));
        clock.advance(299);
        assertFalse(rates.refused("C2"));
        assertTrue(rates.refused("C1"));
        for (int i=0;i<12;i++) assertFalse(rates.refused("C1"));
        clock.advance(301);
        for (int i=0;i<9;i++) assertFalse(rates.refused("C1"));
        assertTrue(rates.refused("C1"));
    }

    @Test void timeoutInterruptsSlowReadAndPreventsNewCalls() {
        var budget=new TurnBudget(Duration.ofMillis(50));
        var failure=assertThrows(TurnBudget.Limit.class,()->budget.withinTime(()->{
            try { Thread.sleep(5000); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            return "fin";
        }));
        assertEquals("LIMITE_DUREE",failure.rule);
        assertThrows(TurnBudget.Limit.class,()->budget.reserve(new Prompt("encore")));
    }

    @Test void tokenLimitAndParallelToolRequestsAreBounded() {
        var budget=new TurnBudget();
        var tooLong=new Prompt(" bonjour".repeat(33000));
        assertEquals("LIMITE_JETONS",assertThrows(TurnBudget.Limit.class,()->budget.reserve(tooLong)).rule);
        assertEquals(0,budget.calls);
        var calls=IntStream.range(0,9).mapToObj(i->new AssistantMessage.ToolCall(
            String.valueOf(i),"function","mesCommandes","{}")).toList();
        var response=new ChatResponse(List.of(new Generation(
            AssistantMessage.builder().content("").toolCalls(calls).build())));
        int input=budget.reserve(new Prompt("bonjour"));
        assertEquals("LIMITE_OUTILS",assertThrows(TurnBudget.Limit.class,()->budget.account(response,input)).rule);
    }
}
