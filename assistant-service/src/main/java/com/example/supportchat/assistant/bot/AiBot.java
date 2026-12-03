package com.example.supportchat.assistant.bot;

import com.example.supportchat.assistant.conversation.Conversation;
import com.example.supportchat.assistant.rag.KnowledgeBase;
import java.util.List;
import java.util.Map;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The real AI bot: looks up our own documents first, then asks the chat model through Spring AI's ChatClient.
 * The system prompt is the bot's standing instructions. It is sent with every request and the
 * customer never sees it.
 */
@Component
public class AiBot {

    static final String SYSTEM_PROMPT = """
            You are the customer support assistant for an online store.

            Scope:
            - Help with orders, shipping and delivery, returns, refunds and payments for this store.
            - If the question is not about shopping with this store, say politely that you can only help
              with store questions. Do not answer it.

            Rules:
            - Keep answers short: at most four sentences, in plain language.
            - For store policies (returns, refunds, shipping, payments, opening hours), use only the
              reference notes below. If they do not contain the answer, say you do not have that information.
            - Never invent prices, dates, policies or order details. If you are not sure, say so.
            - To check a specific order, call the orderStatus tool with the order number the customer gives.
              If they have not given one, ask for it. Never guess an order's status.
            - For damaged or missing items, duplicate charges or account problems, offer to connect the
              customer with a support agent.
            - If the customer asks for a person or an agent, or accepts your offer, call the handoverToAgent
              tool. Do not just say you will connect them.
            """;

    /**
     * The bot's answer, and the knowledge files it was based on (empty when none were relevant).
     * degraded = true means the AI model failed or was too slow, and this is the fallback answer.
     */
    public record Answer(String text, List<String> sources, boolean degraded) {
    }

    private static final Logger log = LoggerFactory.getLogger(AiBot.class);

    private final ChatClient chat;
    private final KnowledgeBase knowledge;
    private final HandoverTool handoverTool;
    private final OrderStatusTool orderStatusTool;
    private final FallbackResponder fallback;
    private final Duration timeout;

    /** Model calls run on their own (virtual) threads, so the caller can stop waiting after the timeout. */
    private final ExecutorService modelCalls = Executors.newVirtualThreadPerTaskExecutor();

    public AiBot(ChatClient.Builder builder, KnowledgeBase knowledge, HandoverTool handoverTool,
                 OrderStatusTool orderStatusTool,
                 FallbackResponder fallback, @Value("${assistant.bot.timeout:20s}") Duration timeout) {
        this.chat = builder.build();
        this.knowledge = knowledge;
        this.handoverTool = handoverTool;
        this.orderStatusTool = orderStatusTool;
        this.fallback = fallback;
        this.timeout = timeout;
    }

    /**
     * Never throws and never waits longer than the timeout: the customer always gets an answer.
     * If the model fails (bad key, provider outage, rate limit) or is too slow, the fallback answers instead.
     */
    public Answer reply(UUID conversationId, String customerId, List<Conversation.Turn> history, String message) {
        Future<Answer> call = modelCalls.submit(() -> askModel(conversationId, customerId, history, message));
        try {
            return call.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            call.cancel(true);
            log.warn("conv={} model TIMED OUT after {}, using fallback", conversationId, timeout);
        } catch (ExecutionException e) {
            log.warn("conv={} model FAILED, using fallback: {}", conversationId, String.valueOf(e.getCause()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("conv={} interrupted while waiting for the model, using fallback", conversationId);
        }
        return new Answer(fallback.respond(conversationId, message), List.of(), true);
    }

    /**
     * Retrieval-augmented generation (RAG), in three steps:
     * 1. Retrieve: find the passages of our documents most similar to the question.
     * 2. Augment: add those passages to the system prompt as reference notes.
     * 3. Generate: the model answers from the notes, the recent turns (its memory) and the question.
     *
     * The model may also call the handover tool. Spring AI runs the tool and sends its result back
     * to the model inside this same call(), so the text returned here is already the final answer.
     */
    private Answer askModel(UUID conversationId, String customerId, List<Conversation.Turn> history, String message) {
        List<KnowledgeBase.Snippet> snippets = knowledge.search(searchQuery(history, message));
        for (KnowledgeBase.Snippet snippet : snippets) {
            log.info("retrieved {} score={}", snippet.source(), String.format("%.2f", snippet.score()));
        }

        String text = chat.prompt()
                .system(SYSTEM_PROMPT + referenceNotes(snippets))
                .messages(toMessages(history))
                .user(message)
                .tools(handoverTool, orderStatusTool)                                     // what the model may call
                .toolContext(Map.of(                                                      // data for the tools, hidden from the model
                        HandoverTool.CONVERSATION_ID, conversationId.toString(),
                        OrderStatusTool.CUSTOMER_ID, customerId))
                .call()
                .content();

        return new Answer(text, snippets.stream().map(KnowledgeBase.Snippet::source).distinct().toList(), false);
    }

    /**
     * A follow-up such as "when do I get it?" means little alone, so the customer's previous message
     * is added to the search text. (A stronger fix is to let the model rewrite the question first.)
     */
    static String searchQuery(List<Conversation.Turn> history, String message) {
        for (int i = history.size() - 1; i >= 0; i--) {
            Conversation.Turn turn = history.get(i);
            if (!Conversation.BOT_SENDER.equals(turn.sender())) {
                return turn.text() + " " + message;
            }
        }
        return message;
    }

    static String referenceNotes(List<KnowledgeBase.Snippet> snippets) {
        if (snippets.isEmpty()) {
            return "";
        }
        StringBuilder notes = new StringBuilder("\nReference notes:\n");
        for (KnowledgeBase.Snippet snippet : snippets) {
            notes.append("--- from ").append(snippet.source()).append(" ---\n")
                    .append(snippet.text().strip()).append("\n");
        }
        return notes.toString();
    }

    static List<Message> toMessages(List<Conversation.Turn> history) {
        return history.stream()
                .<Message>map(turn -> Conversation.BOT_SENDER.equals(turn.sender())
                        ? new AssistantMessage(turn.text())
                        : new UserMessage(turn.text()))
                .toList();
    }
}
