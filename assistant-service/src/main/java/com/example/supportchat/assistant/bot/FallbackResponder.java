package com.example.supportchat.assistant.bot;

import com.example.supportchat.assistant.handover.HandoverService;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * What the bot says when the AI model fails or is too slow. No model is used here.
 * The most important rule: reaching a human must still work when the AI is down.
 */
@Component
public class FallbackResponder {

    private static final Logger log = LoggerFactory.getLogger(FallbackResponder.class);

    static final String TROUBLE = "I'm having trouble answering right now. ";
    static final String CONNECTING = "I'm connecting you with a support agent. The agent chat is opening now.";
    static final String NOTHING_WORKS =
            "I can't answer right now, and I couldn't reach our agents either. Please try again in a few minutes.";
    static final String TRY_AGAIN = TROUBLE + "Please try again in a moment, or ask for a support agent.";

    private final CannedBot canned;
    private final HandoverService handovers;

    public FallbackResponder(CannedBot canned, HandoverService handovers) {
        this.canned = canned;
        this.handovers = handovers;
    }

    public String respond(UUID conversationId, String message) {
        // 1. The customer wants a person: hand over directly, without the model.
        if (canned.asksForPerson(message)) {
            try {
                handovers.handover(conversationId, "Customer asked for a person while the assistant was unavailable");
                return CONNECTING;
            } catch (HandoverService.HandoverFailedException e) {
                log.warn("conv={} fallback handover failed too: {}", conversationId, e.getMessage());
                return NOTHING_WORKS;
            }
        }
        // 2. A common question: give the fixed basic answer.
        // 3. Anything else: be honest and offer the two ways forward.
        return canned.knownAnswer(message)
                .map(answer -> TROUBLE + "Here is a basic answer: " + answer)
                .orElse(TRY_AGAIN);
    }
}
