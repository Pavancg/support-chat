package com.example.supportchat.assistant.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.supportchat.assistant.conversation.Conversation;
import com.example.supportchat.assistant.conversation.ConversationStore;
import com.example.supportchat.assistant.chatservice.ChatServiceClient;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

class HandoverServiceTest {

    private static final UUID CONV = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final ChatServiceClient.HandoverResult OK =
            new ChatServiceClient.HandoverResult(CONV, 7L, "COMPLETED", true);

    private final ConversationStore store = mock(ConversationStore.class);
    private final ChatServiceClient chatService = mock(ChatServiceClient.class);
    // 3 attempts, no waiting between them, so the tests run instantly.
    private final HandoverService service = new HandoverService(store, chatService, "store-support-chat", 3, Duration.ZERO);

    @Test
    void marksPendingBeforeCallingChatServiceAndHandedOverAfter() {
        conversationIn(Conversation.Status.BOT);
        when(chatServiceCall()).thenReturn(OK);
        Conversation done = mock(Conversation.class);
        when(store.markHandedOver(CONV, 7L)).thenReturn(done);

        assertThat(service.handover(CONV, "asked for a person")).isSameAs(done);

        InOrder order = inOrder(store, chatService);
        order.verify(store).markHandoverPending(CONV);
        order.verify(chatService).handover(CONV, "store-support-chat", "cust-1", "asked for a person");
        order.verify(store).markHandedOver(CONV, 7L);
    }

    @Test
    void retriesATimeoutAndSucceeds() {
        conversationIn(Conversation.Status.BOT);
        when(chatServiceCall()).thenThrow(new ResourceAccessException("Read timed out")).thenReturn(OK);

        service.handover(CONV, "reason");

        verify(chatService, times(2)).handover(eq(CONV), anyString(), anyString(), any());
        verify(store).markHandedOver(CONV, 7L);
    }

    @Test
    void givesUpAfterMaxAttemptsAndStaysPending() {
        conversationIn(Conversation.Status.BOT);
        when(chatServiceCall()).thenThrow(HttpServerErrorException.create(
                HttpStatus.SERVICE_UNAVAILABLE, "Unavailable", HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> service.handover(CONV, "reason"))
                .isInstanceOf(HandoverService.HandoverFailedException.class);

        verify(chatService, times(3)).handover(eq(CONV), anyString(), anyString(), any());
        verify(store).markHandoverPending(CONV);
        verify(store, never()).markHandedOver(any(), any());
    }

    @Test
    void doesNotRetryWhenChatServiceRefuses() {
        conversationIn(Conversation.Status.BOT);
        when(chatServiceCall()).thenThrow(HttpClientErrorException.create(
                HttpStatus.FORBIDDEN, "Forbidden", HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> service.handover(CONV, "reason"))
                .isInstanceOf(HandoverService.HandoverFailedException.class);

        verify(chatService, times(1)).handover(eq(CONV), anyString(), anyString(), any());
    }

    @Test
    void alreadyHandedOverDoesNotCallChatServiceAgain() {
        Conversation conversation = conversationIn(Conversation.Status.HANDED_OVER);

        assertThat(service.handover(CONV, "reason")).isSameAs(conversation);

        verifyNoInteractions(chatService);
        verify(store, never()).markHandoverPending(any());
    }

    @Test
    void pendingHandoverIsRetriedWithoutMarkingItAgain() {
        conversationIn(Conversation.Status.HANDOVER_PENDING);
        when(chatServiceCall()).thenReturn(OK);

        service.handover(CONV, "retry");

        verify(store, never()).markHandoverPending(any());
        verify(store).markHandedOver(CONV, 7L);
    }

    private Conversation conversationIn(Conversation.Status status) {
        Conversation conversation = mock(Conversation.class);
        when(conversation.status()).thenReturn(status);
        when(conversation.customerId()).thenReturn("cust-1");
        when(store.find(CONV)).thenReturn(Optional.of(conversation));
        return conversation;
    }

    private ChatServiceClient.HandoverResult chatServiceCall() {
        return chatService.handover(eq(CONV), anyString(), anyString(), any());
    }
}
