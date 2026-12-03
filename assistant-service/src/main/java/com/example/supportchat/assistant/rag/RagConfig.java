package com.example.supportchat.assistant.rag;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Which vector store holds the document vectors is a setting: spring.ai.vectorstore.type
 *   qdrant -> Spring AI creates a QdrantVectorStore from the spring.ai.vectorstore.qdrant.* settings (no code here)
 *   simple -> the in-memory store below (used by the build's test, and handy without Docker)
 * The rest of the code only uses the VectorStore interface, so it does not change.
 */
@Configuration
public class RagConfig {

    @Bean
    @ConditionalOnProperty(name = "spring.ai.vectorstore.type", havingValue = "simple")
    VectorStore simpleVectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }
}
