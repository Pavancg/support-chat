package com.example.supportchat.assistant.bot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.supportchat.assistant.handover.HandoverService;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FallbackResponderTest {

    private static final UUID CONV = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");

    private final HandoverService handovers = mock(HandoverService.class);
    private final FallbackResponder fallback = new FallbackResponder(new CannedBot(), handovers);

    @Test
    void askingForAPersonHandsOverWithoutTheModel() {
        String reply = fallback.respond(CONV, "I want to talk to a human");

        assertThat(reply).isEqualTo(FallbackResponder.CONNECTING);
        verify(handovers).handover(eq(CONV), any());
    }

    @Test
    void saysSoWhenAgentsCannotBeReachedEither() {
        when(handovers.handover(eq(CONV), any()))
                .thenThrow(new HandoverService.HandoverFailedException("chat-service is down"));

        assertThat(fallback.respond(CONV, "connect me to an agent")).isEqualTo(FallbackResponder.NOTHING_WORKS);
    }

    @Test
    void commonQuestionGetsTheBasicAnswer() {
        String reply = fallback.respond(CONV, "How do I return an item?");

        assertThat(reply).startsWith(FallbackResponder.TROUBLE).contains("returned within 30 days");
        verifyNoInteractions(handovers);
    }

    @Test
    void anythingElseAsksToTryAgain() {
        assertThat(fallback.respond(CONV, "Do you sell gift cards?")).isEqualTo(FallbackResponder.TRY_AGAIN);
        verifyNoInteractions(handovers);
    }
}
