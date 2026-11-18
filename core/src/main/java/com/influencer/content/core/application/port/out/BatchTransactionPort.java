package com.influencer.content.core.application.port.out;

/** Runs one bounded background-job page in an independent transaction. */
public interface BatchTransactionPort {

    BatchTransactionPort NO_OP = work -> work.run();

    void requiresNew(Runnable work);
}
