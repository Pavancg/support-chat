package com.example.supportchat.assistant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

// The build must not call the model or need Qdrant: no document loading, in-memory vector store.
@SpringBootTest(properties = {"assistant.rag.enabled=false", "spring.ai.vectorstore.type=simple"})
@AutoConfigureMockMvc
class AssistantApplicationSmokeTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void contextLoadsAndPingResponds() throws Exception {
        mockMvc.perform(get("/v1/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("assistant-service"))
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
