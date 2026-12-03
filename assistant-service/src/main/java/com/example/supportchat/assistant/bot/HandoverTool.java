package com.example.supportchat.assistant.bot;

import com.example.supportchat.assistant.handover.HandoverService;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * A tool (function) the model may decide to call. The model never runs code itself: it answers
 * "call handoverToAgent with this reason", Spring AI runs this method, and the method's return text
 * goes back to the model, which then writes its final message to the customer.
 */
@Component
public class HandoverTool {

    /** Key under which the application passes the conversation id to the tool. */
    public static final String CONVERSATION_ID = "conversationId";

    private static final Logger log = LoggerFactory.getLogger(HandoverTool.class);

    private final HandoverService handovers;

    public HandoverTool(HandoverService handovers) {
        this.handovers = handovers;
    }

    // The description is what the model reads to decide when to use the tool. Write it like instructions.
    @Tool(description = """
            Connect the customer with a human support agent. Use this when the customer asks for a person, \
            an agent or an agent, or when they agree to your offer to connect them. \
            Do not use it for questions you can answer yourself.""")
    public String handoverToAgent(
            @ToolParam(description = "One short sentence saying why the customer needs an agent") String reason,
            ToolContext toolContext) {
        // The conversation id comes from the application, not from the model:
        // the model cannot hand over somebody else's conversation by inventing an id.
        UUID conversationId = UUID.fromString(String.valueOf(toolContext.getContext().get(CONVERSATION_ID)));
        log.info("conv={} model called handoverToAgent reason={}", conversationId, reason);
        try {
            handovers.handover(conversationId, reason);
            return "Handover completed. Tell the customer that a support agent chat is opening and they should continue there.";
        } catch (HandoverService.HandoverFailedException e) {
            // Return the problem as text, so the model can apologise instead of the request failing.
            return "Handover failed: agents could not be reached right now. Apologise and ask the customer to try again shortly.";
        }
    }
}
