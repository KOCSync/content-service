package com.influencer.content.core.application.port.out;

/** Runs a bounded command or background-job page in an independent transaction. */
public interface BatchTransactionPort {

    BatchTransactionPort NO_OP = work -> work.run();

    void requiresNew(Runnable work);

    /** Execute one atomic command and return its result after commit. */
    default <T> T requiresNewResult(java.util.function.Supplier<T> work) {
        var result = new java.util.concurrent.atomic.AtomicReference<T>();
        requiresNew(() -> result.set(work.get()));
        return result.get();
    }
}
