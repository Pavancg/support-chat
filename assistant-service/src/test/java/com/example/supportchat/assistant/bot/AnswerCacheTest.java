package com.example.supportchat.assistant.bot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class AnswerCacheTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final ObjectMapper json = new ObjectMapper();

    private AnswerCache cache(boolean enabled) {
        when(redis.opsForValue()).thenReturn(values);
        return new AnswerCache(redis, json, enabled, Duration.ofHours(24), "v1", "gpt-4o-mini");
    }

    @Test
    void sameQuestionWithDifferentCaseAndPunctuationIsTheSame() {
        assertThat(AnswerCache.normalize("  How do I RETURN an item?? "))
                .isEqualTo(AnswerCache.normalize("how do i return an ITEM"))
                .isEqualTo("how do i return an item");
    }

    @Test
    void storedAnswerIsFoundAgainForTheSameQuestion() throws Exception {
        AnswerCache cache = cache(true);
        AnswerCache.CachedAnswer answer = new AnswerCache.CachedAnswer("Returns are accepted within 30 days.", List.of("returns.md"));

        cache.store("How do I return an item?", answer);
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), value.capture(), eq(Duration.ofHours(24)));

        when(values.get(key.getValue())).thenReturn(value.getValue());
        assertThat(cache.find("how do I return an item")).contains(answer);
        assertThat(cache.stats().hits()).isEqualTo(1);
    }

    @Test
    void redisDownCountsAsAMissInsteadOfFailing() {
        AnswerCache cache = cache(true);
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis is down"));

        assertThat(cache.find("How do I return an item?")).isEmpty();
        assertThat(cache.stats().errors()).isEqualTo(1);
    }

    @Test
    void disabledCacheNeverTouchesRedis() {
        AnswerCache cache = cache(false);

        assertThat(cache.find("How do I return an item?")).isEmpty();
        cache.store("How do I return an item?", new AnswerCache.CachedAnswer("x", List.of()));

        org.mockito.Mockito.verifyNoInteractions(values);
    }
}
