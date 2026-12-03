package com.example.supportchat.assistant.controller;

import com.example.supportchat.assistant.bot.AnswerCache;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/answer-cache")
@Tag(name = "Answer cache", description = "How often frequent questions were answered without calling the model")
public class AnswerCacheController {

    private final AnswerCache cache;

    public AnswerCacheController(AnswerCache cache) {
        this.cache = cache;
    }

    @Operation(summary = "Hits, misses and hit rate of the answer cache since this instance started.")
    @GetMapping("/stats")
    public AnswerCache.Stats stats() {
        return cache.stats();
    }
}
