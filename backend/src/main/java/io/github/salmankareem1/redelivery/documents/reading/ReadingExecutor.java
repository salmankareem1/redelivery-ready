package io.github.salmankareem1.redelivery.documents.reading;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;

/**
 * Runs document reading in the background, one document at a time (which also keeps the API spend predictable).
 * Its own type rather than a plain Executor, so it doesn't replace Spring Boot's default task executor.
 */
public class ReadingExecutor implements AutoCloseable {

    private final Executor delegate;

    public ReadingExecutor(Executor delegate) {
        this.delegate = delegate;
    }

    public void submit(Runnable task) {
        delegate.execute(task);
    }

    @Override
    public void close() {
        if (delegate instanceof ExecutorService service) {
            service.shutdown();
        }
    }
}
