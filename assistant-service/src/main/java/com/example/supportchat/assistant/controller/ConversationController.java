package com.example.supportchat.assistant.controller;

import com.example.supportchat.assistant.bot.AiBot;
import com.example.supportchat.assistant.bot.AnswerCache;
import com.example.supportchat.assistant.conversation.Conversation;
import com.example.supportchat.assistant.conversation.ConversationStore;
import com.example.supportchat.assistant.handover.HandoverService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The AI side of the chat (the "bot chat window"): the customer talks to the bot here,
 * and can ask to be handed over to a human agent. After the handover, chat-service owns the conversation.
 * A mock: there is no login, the customer id is simply passed in.
 */
@RestController
@RequestMapping("/v1/conversations")
@Tag(name = "Bot conversations", description = "Customer and bot chat, its saved history, and the handover to a human agent")
public class ConversationController {

    private static final Logger log = LoggerFactory.getLogger(ConversationController.class);

    public record StartRequest(String customerId) {
    }

    public record MessageRequest(String text) {
    }

    public record HandoverRequest(String reason) {
    }

    /** A conversation with its most recent messages (oldest first), for showing the chat in the app. */
    public record ConversationView(UUID conversationId, String customerId, Conversation.Status status,
                                   Long chatChannelId, List<Conversation.Turn> recentMessages) {
    }

    public record ConversationSummary(UUID conversationId, Conversation.Status status, Long chatChannelId,
                                      Instant lastActiveAt) {
    }

    /**
     * The bot's answer and the knowledge files it used. status becomes HANDED_OVER (with the chat-service channel)
     * when the bot connected the customer to an agent during this answer. degraded = true means the AI
     * model was unavailable and this is the fallback answer. cached = true means the answer came from the
     * answer cache and the model was not called.
     */
    public record BotReply(UUID conversationId, String reply, List<String> sources,
                           Conversation.Status status, Long chatChannelId, boolean degraded, boolean cached) {
    }

    public record HandoverView(UUID conversationId, Conversation.Status status, Long chatChannelId,
                               String handover, String next) {
    }

    private final ConversationStore store;
    private final AiBot bot;
    private final HandoverService handovers;
    private final AnswerCache answerCache;
    private final int botHistoryTurns;
    private final int historyPageSize;

    public ConversationController(ConversationStore store, AiBot bot, HandoverService handovers,
                                  AnswerCache answerCache,
                                  @Value("${assistant.bot.history-turns:3}") int botHistoryTurns,
                                  @Value("${assistant.history.page-size:20}") int historyPageSize) {
        this.store = store;
        this.bot = bot;
        this.handovers = handovers;
        this.answerCache = answerCache;
        this.botHistoryTurns = botHistoryTurns;
        this.historyPageSize = historyPageSize;
    }

    @Operation(summary = "Start a bot conversation. Returns the conversationId used everywhere afterwards.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationView start(@RequestBody StartRequest request) {
        if (request == null || request.customerId() == null || request.customerId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "customerId is required");
        }
        Conversation conversation = store.create(request.customerId().trim());
        log.info("conv={} started for customer={}", conversation.id(), conversation.customerId());
        return view(conversation);
    }

    @Operation(summary = "App opens: the customer's conversations, most recently active first.")
    @GetMapping
    public List<ConversationSummary> listForCustomer(@RequestParam String customerId) {
        return store.findByCustomer(customerId).stream()
                .map(c -> new ConversationSummary(c.id(), c.status(), c.chatChannelId(), c.updatedAt()))
                .toList();
    }

    @Operation(summary = "A conversation with its last saved messages (the history shown when the chat opens).")
    @GetMapping("/{conversationId}")
    public ConversationView get(@PathVariable UUID conversationId) {
        return view(require(conversationId));
    }

    @Operation(summary = "Customer sends a message; the bot answers. Refused once the conversation is handed over.")
    @PostMapping("/{conversationId}/messages")
    public BotReply message(@PathVariable UUID conversationId, @RequestBody MessageRequest request) {
        Conversation conversation = require(conversationId);
        if (request == null || request.text() == null || request.text().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "text is required");
        }
        if (conversation.status() == Conversation.Status.HANDED_OVER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This conversation was handed over to an agent. Continue in the agent chat (chat-service channel "
                            + conversation.chatChannelId() + ").");
        }
        if (conversation.status() == Conversation.Status.HANDOVER_PENDING) {
            // The customer asked for a human: the bot no longer answers, but the message is kept.
            String waiting = "We're connecting you to a support agent. Please wait a moment.";
            store.addTurn(conversationId, conversation.customerId(), request.text());
            store.addTurn(conversationId, Conversation.BOT_SENDER, waiting);
            return new BotReply(conversationId, waiting, List.of(), conversation.status(), null, false, false);
        }

        // 1. The bot's memory: the last few saved turns, loaded before this message is added.
        List<Conversation.Turn> memory = store.lastTurns(conversationId, botHistoryTurns);

        // 1b. The first question of a conversation stands on its own (no earlier turns change its meaning),
        //     so an earlier answer to the same question can be reused without calling the model.
        boolean standalone = memory.isEmpty();
        if (standalone) {
            Optional<AnswerCache.CachedAnswer> cached = answerCache.find(request.text());
            if (cached.isPresent()) {
                store.addTurn(conversationId, conversation.customerId(), request.text());
                store.addTurn(conversationId, Conversation.BOT_SENDER, cached.get().text());
                log.info("conv={} answered from the cache (no model call)", conversationId);
                return new BotReply(conversationId, cached.get().text(), cached.get().sources(),
                        conversation.status(), conversation.chatChannelId(), false, true);
            }
        }

        // 2. Save the customer's message first, so it is never lost even if the model fails.
        store.addTurn(conversationId, conversation.customerId(), request.text());

        // 3. Ask the model. No database transaction is open here: the call can take seconds.
        //    It never throws: if the model fails or is too slow, the answer is a fallback (degraded = true).
        AiBot.Answer answer = bot.reply(conversationId, conversation.customerId(), memory, request.text());

        // 4. Save the bot's answer.
        store.addTurn(conversationId, Conversation.BOT_SENDER, answer.text());
        log.info("conv={} bot answered (memory={} turns, sources={})", conversationId, memory.size(), answer.sources());

        // 5. The model may have handed the conversation over during its answer: tell the app, so it can open the agent chat.
        Conversation now = require(conversationId);

        // 6. Remember a good answer to a standalone question for the next customer who asks the same.
        //    Never a fallback answer, and never one where the model started a handover.
        if (standalone && !answer.degraded() && now.status() == Conversation.Status.BOT) {
            answerCache.store(request.text(), new AnswerCache.CachedAnswer(answer.text(), answer.sources()));
        }
        return new BotReply(conversationId, answer.text(), answer.sources(), now.status(), now.chatChannelId(),
                answer.degraded(), false);
    }

    @Operation(summary = "Hand the conversation over to a human agent in chat-service. Safe to repeat.")
    @PostMapping("/{conversationId}/handover")
    public HandoverView handover(@PathVariable UUID conversationId,
                                 @RequestBody(required = false) HandoverRequest request) {
        require(conversationId);
        try {
            Conversation handedOver = handovers.handover(conversationId, request == null ? null : request.reason());
            return handoverView(handedOver, "COMPLETED");
        } catch (HandoverService.HandoverFailedException e) {
            // 503: try again later. The request is saved as HANDOVER_PENDING and is also retried in the background.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "We're having trouble connecting you to an agent. Please try again. (" + e.getMessage() + ")");
        }
    }

    private Conversation require(UUID conversationId) {
        return store.find(conversationId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "No conversation " + conversationId));
    }

    private ConversationView view(Conversation c) {
        return new ConversationView(c.id(), c.customerId(), c.status(), c.chatChannelId(),
                store.lastTurns(c.id(), historyPageSize));
    }

    private static HandoverView handoverView(Conversation c, String handover) {
        return new HandoverView(c.id(), c.status(), c.chatChannelId(), handover,
                "Open the agent chat: chat-service channel " + c.chatChannelId() + " for this conversationId.");
    }
}
