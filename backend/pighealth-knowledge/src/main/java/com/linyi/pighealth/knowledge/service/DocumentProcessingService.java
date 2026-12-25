package com.linyi.pighealth.knowledge.service;

import dev.docindex.app.JDocIndex.DocumentProcessor;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

@Service
public class DocumentProcessingService {
    private final DocumentProcessor processor;
    private final ThreadPoolTaskExecutor executor;

    public DocumentProcessingService(DocumentProcessor processor,
            @Qualifier("indexExecutor") ThreadPoolTaskExecutor executor) {
        this.processor = processor;
        this.executor = executor;
    }

    // Generate review artifacts only. Publication requires a separate review decision.
    public CompletableFuture<Path> process(Path source, Path outputRoot) {
        return executor.submitCompletable(() -> processor.process(source, outputRoot));
    }
}
