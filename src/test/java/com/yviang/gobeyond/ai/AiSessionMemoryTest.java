package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.ai.AiSessionMemory.Conversation;
import com.yviang.gobeyond.ai.AiSessionMemory.Owner;
import com.yviang.gobeyond.ai.dto.AiCard;
import com.yviang.gobeyond.exception.ForbiddenException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiSessionMemoryTest {

    @Test
    void ownershipSurvivesTurnsAndClearDetachesInFlightHistory() {
        AiSessionMemory memory = new AiSessionMemory();
        Owner owner = new Owner(null, "servlet-guest");
        Owner stranger = new Owner(12L, null);
        Conversation old = memory.open("conversation", owner);
        old.appendTurn("first", "reply");
        assertSame(old, memory.open("conversation", owner));
        assertEquals(2, old.messages().size());
        assertThrows(ForbiddenException.class, () -> memory.open("conversation", stranger));
        assertThrows(ForbiddenException.class, () -> memory.clear("conversation", stranger));

        memory.clear("conversation", owner);
        old.appendTurn("late", "response from an earlier turn");
        assertTrue(memory.open("conversation", owner).messages().isEmpty());
    }

    @Test
    void redactsCredentialFromToolProgressAndNestedCards() {
        String fixture = "test-credential";
        List<String> progress = new ArrayList<>();
        AiToolContext.init(progress::add, EffectiveAiConfig.builder().apiKey(fixture).build());
        try {
            AiToolContext.addStep("tool output " + fixture);
            AiToolContext.addCard(AiCard.builder().title(fixture)
                    .payload(Map.of("items", List.of(Map.of("text", fixture)))).build());
            AiToolContext.setPageLink(fixture, "/tours", Map.of("keyword", fixture));

            assertEquals(List.of("tool output ****"), progress);
            assertEquals("****", AiToolContext.getCards().get(0).getTitle());
            assertEquals(Map.of("items", List.of(Map.of("text", "****"))), AiToolContext.getCards().get(0).getPayload());
            assertEquals(Map.of("keyword", "****"), AiToolContext.getPageLink().get("query"));
        } finally {
            AiToolContext.clear();
        }
    }
}
