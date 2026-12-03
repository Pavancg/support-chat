package com.example.supportchat.chat.biz.bot;

import com.example.supportchat.chat.biz.broker.EventSaved;
import com.example.supportchat.chat.biz.common.LogContext;
import com.example.supportchat.chat.extension.BotProvider;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.EventResponse;
import com.example.supportchat.chat.protocol.event.EventType;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.Order;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Decides whether a saved customer message should be answered by a bot, and runs the bot in the background.
 * Only saved MESSAGE events from a CUSTOMER wake the bot, so the bot can never reply to itself or to an agent.
 */
@Slf4j
@Component
public class BotRouter {

    private final BotReplyService replies;
    private final TaskExecutor botExecutor;

    public BotRouter(BotReplyService replies, @Qualifier("botExecutor") TaskExecutor botExecutor) {
        this.replies = replies;
        this.botExecutor = botExecutor;
    }

    // Order 2: runs after EventPublisher (order 1), so the customer's message is delivered before the bot starts.
    @Order(2)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEventSaved(EventSaved saved) {
        EventResponse event = saved.event();
        if (event.type() != EventType.MESSAGE || event.senderRole() != RoleType.CUSTOMER || event.id() == null) {
            return;
        }
        if (!(event.payload().get("text") instanceof String message)) {
            return;
        }
        try {
            botExecutor.execute(() -> answer(saved, message));
        } catch (TaskRejectedException busy) {
            log.warn("bot busy: no reply for sequence={}", event.sequence());
        }
    }

    private void answer(EventSaved saved, String message) {
        // A different thread: the request's logging context is not here, so set the ids again.
        MDC.put(LogContext.CONVERSATION_ID, String.valueOf(saved.conversationId()));
        MDC.put(LogContext.CHANNEL_ID, String.valueOf(saved.channelId()));
        MDC.put(LogContext.EVENT_ID, String.valueOf(saved.event().eventId()));
        try {
            Optional<BotProvider> bot = replies.botFor(saved.channelId());
            if (bot.isEmpty()) {
                return;
            }
            // The bot runs outside any transaction or lock: a slow bot must not block the channel.
            String reply = bot.get().reply(message);
            replies.saveReply(saved.channelId(), bot.get(), reply, saved.event().eventId());
        } catch (RuntimeException ex) {
            log.warn("bot reply FAILED for sequence={}: {}", saved.event().sequence(), ex.toString());
        } finally {
            MDC.clear();
        }
    }
}
