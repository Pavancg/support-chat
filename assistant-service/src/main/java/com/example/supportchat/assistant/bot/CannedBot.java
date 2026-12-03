package com.example.supportchat.assistant.bot;

import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Fixed answers by keyword, with no AI involved. Used only as the fallback when the model
 * cannot answer, so the customer still gets something useful for the most common questions.
 */
@Component
public class CannedBot {

    public Optional<String> knownAnswer(String message) {
        String text = message.toLowerCase(Locale.ROOT);
        if (text.contains("return")) {
            return Optional.of("Most items can be returned within 30 days of delivery from \"My orders\".");
        }
        if (text.contains("refund")) {
            return Optional.of("Refunds go back to the original payment method, usually within 5 to 10 business days.");
        }
        if (text.contains("shipping") || text.contains("delivery")) {
            return Optional.of("Standard delivery takes 3 to 5 business days and is free on orders over 50 dollars.");
        }
        return Optional.empty();
    }

    /** A plain keyword check: does the customer want a human? */
    public boolean asksForPerson(String message) {
        String text = message.toLowerCase(Locale.ROOT);
        return text.contains("agent") || text.contains("human") || text.contains("representative")
                || text.contains("person") || text.contains("someone");
    }
}
