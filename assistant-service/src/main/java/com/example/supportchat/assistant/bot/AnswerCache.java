package com.example.supportchat.assistant.bot;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Answers to frequent standalone questions, kept in Redis so the model is not called (and paid) again.
 *
 * Exact match only: the question is normalised (lower case, punctuation and extra spaces removed) and hashed.
 * The key also carries a version made from the model name, the system prompt, the knowledge files and a manual
 * version: change any of them and every old answer becomes unreachable, so stale answers are never served.
 *
 * Redis is an optimisation, never a requirement: if it is slow or down, the cache reports a miss and the
 * model answers as usual.
 */
@Component
public class AnswerCache {

    private static final Logger log = LoggerFactory.getLogger(AnswerCache.class);
    private static final String PREFIX = "assistant:answer:";

    public record CachedAnswer(String text, List<String> sources) {
    }

    /** Counted by this instance since it started. */
    public record Stats(boolean enabled, String version, long hits, long misses, long stored, long errors,
                        double hitRate) {
    }

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final boolean enabled;
    private final Duration ttl;
    private final String version;
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong misses = new AtomicLong();
    private final AtomicLong stored = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();

    public AnswerCache(StringRedisTemplate redis, ObjectMapper json,
                       @Value("${assistant.answer-cache.enabled:true}") boolean enabled,
                       @Value("${assistant.answer-cache.ttl:24h}") Duration ttl,
                       @Value("${assistant.answer-cache.version:v1}") String manualVersion,
                       @Value("${spring.ai.openai.chat.options.model:unknown}") String model) {
        this.redis = redis;
        this.json = json;
        this.enabled = enabled;
        this.ttl = ttl;
        this.version = sha256(manualVersion + "|" + model + "|" + AiBot.SYSTEM_PROMPT + "|" + knowledgeFingerprint())
                .substring(0, 12);
        log.info("answer cache {} (version {}, ttl {})", enabled ? "ON" : "OFF", version, ttl);
    }

    public Optional<CachedAnswer> find(String question) {
        if (!enabled) {
            return Optional.empty();
        }
        try {
            String value = redis.opsForValue().get(key(question));
            if (value == null) {
                misses.incrementAndGet();
                return Optional.empty();
            }
            hits.incrementAndGet();
            return Optional.of(json.readValue(value, CachedAnswer.class));
        } catch (Exception e) {
            // Redis down, too slow, or an unreadable entry: behave like a miss, never fail the customer.
            errors.incrementAndGet();
            log.warn("answer cache read failed, asking the model instead: {}", e.toString());
            return Optional.empty();
        }
    }

    public void store(String question, CachedAnswer answer) {
        if (!enabled) {
            return;
        }
        try {
            redis.opsForValue().set(key(question), json.writeValueAsString(answer), ttl);
            stored.incrementAndGet();
        } catch (Exception e) {
            errors.incrementAndGet();
            log.warn("answer cache write failed (the answer was still sent): {}", e.toString());
        }
    }

    public Stats stats() {
        long h = hits.get();
        long m = misses.get();
        double rate = h + m == 0 ? 0.0 : (double) h / (h + m);
        return new Stats(enabled, version, h, m, stored.get(), errors.get(), rate);
    }

    /** "  How do I RETURN an item?? " and "how do i return an ITEM" become the same text, so they share one entry. */
    static String normalize(String question) {
        return question.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private String key(String question) {
        return PREFIX + version + ":" + sha256(normalize(question));
    }

    /** Changes whenever a knowledge file is added, removed or edited. */
    private static String knowledgeFingerprint() {
        try {
            Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:knowledge/*.md");
            Arrays.sort(files, Comparator.comparing(f -> String.valueOf(f.getFilename())));
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Resource file : files) {
                digest.update(String.valueOf(file.getFilename()).getBytes(StandardCharsets.UTF_8));
                try (InputStream in = file.getInputStream()) {
                    digest.update(in.readAllBytes());
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            return "unknown";
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
