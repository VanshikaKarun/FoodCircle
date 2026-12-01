package com.vkarun.foodcircle.common;

import com.vkarun.foodcircle.service.ReviewEmbeddingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

// Runs once at startup, only when started with --embed-reviews (like --import-osm, D21).
// Gives every review without a vector its vector, batch by batch. Re-runnable: done reviews are not fetched again.
// The loop lives HERE, not in the service: each embedBatch call goes through Spring's proxy, so each batch is its own
// transaction. A loop inside the service calling its own @Transactional method would bypass the proxy (self-invocation).
@Component
public class EmbeddingBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingBackfillRunner.class);

    private final ReviewEmbeddingService embeddingService;

    public EmbeddingBackfillRunner(ReviewEmbeddingService embeddingService) {
        this.embeddingService = embeddingService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption("embed-reviews")) {
            return;
        }
        long start = System.nanoTime();
        int batches = 0;

        long afterId = 0;   // every review id is bigger than 0
        while (true) {
            long lastId = embeddingService.embedBatch(afterId);   // an Ollama failure throws here and stops the run
            if (lastId == afterId) {
                break;   // nothing was left after afterId
            }
            afterId = lastId;
            batches++;
        }

        long ms = (System.nanoTime() - start) / 1_000_000;
        log.info("review embedding finished: {} batches in {} ms", batches, ms);
    }
}
