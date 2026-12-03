package com.example.supportchat.assistant.rag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/**
 * The bot's reference documents (src/main/resources/knowledge/*.md).
 *
 * Loading (once, at startup): read each file, split it into chunks, turn every chunk into a vector
 * (an "embedding") and store it.
 * Searching (for every question): turn the question into a vector and return the chunks whose vectors
 * are closest to it.
 */
@Component
public class KnowledgeBase implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBase.class);

    /** One retrieved passage: which file it came from, its text, and how similar it is to the question (0 to 1). */
    public record Snippet(String source, String text, double score) {
    }

    private final VectorStore vectorStore;
    private final boolean enabled;
    private final int topK;
    private final double similarityThreshold;
    private volatile boolean loaded = false;

    public KnowledgeBase(VectorStore vectorStore,
                         @Value("${assistant.rag.enabled:true}") boolean enabled,
                         @Value("${assistant.rag.top-k:3}") int topK,
                         @Value("${assistant.rag.similarity-threshold:0.30}") double similarityThreshold) {
        this.vectorStore = vectorStore;
        this.enabled = enabled;
        this.topK = topK;
        this.similarityThreshold = similarityThreshold;
    }

    /** Runs once after startup. If it fails (for example no API key), the bot still works, without documents. */
    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("knowledge base disabled (assistant.rag.enabled=false)");
            return;
        }
        try {
            List<Document> documents = readDocuments();
            List<Document> chunks = withStableIds(new TokenTextSplitter().apply(documents));
            vectorStore.add(chunks);          // calls the embedding model for every chunk
            loaded = true;
            log.info("knowledge base loaded: {} files, {} chunks", documents.size(), chunks.size());
        } catch (RuntimeException | IOException e) {
            log.warn("knowledge base NOT loaded, the bot will answer without documents: {}", e.toString());
        }
    }

    /** The passages most similar to the query, best first. Empty when nothing is similar enough. */
    public List<Snippet> search(String query) {
        if (!loaded) {
            return List.of();
        }
        List<Document> found = vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(topK)
                .similarityThreshold(similarityThreshold)
                .build());
        List<Snippet> snippets = new ArrayList<>();
        for (Document doc : found) {
            snippets.add(new Snippet(String.valueOf(doc.getMetadata().get("source")), doc.getText(),
                    doc.getScore() == null ? 0.0 : doc.getScore()));
        }
        return snippets;
    }

    /**
     * Gives every chunk an id made from its file name and position (w2.md#0, w2.md#1, ...).
     * The store is now a database that keeps its data, and this loader runs on every start:
     * with random ids each start would add the same chunks again, and searches would return duplicates.
     * With stable ids, adding a chunk again overwrites the same entry (an "upsert").
     */
    static List<Document> withStableIds(List<Document> chunks) {
        Map<String, Integer> positions = new HashMap<>();
        List<Document> result = new ArrayList<>();
        for (Document chunk : chunks) {
            String source = String.valueOf(chunk.getMetadata().get("source"));
            int position = positions.merge(source, 1, Integer::sum) - 1;
            String id = UUID.nameUUIDFromBytes((source + "#" + position).getBytes(StandardCharsets.UTF_8)).toString();
            result.add(new Document(id, chunk.getText(), chunk.getMetadata()));
        }
        return result;
    }

    private static List<Document> readDocuments() throws IOException {
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:knowledge/*.md");
        List<Document> documents = new ArrayList<>();
        for (Resource file : files) {
            String text = new String(file.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            documents.add(new Document(text, Map.of("source", String.valueOf(file.getFilename()))));
        }
        return documents;
    }
}
