package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.BatchTransactionPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class BatchTransactionAdapter implements BatchTransactionPort {

    private final TransactionTemplate requiresNew;

    public BatchTransactionAdapter(PlatformTransactionManager transactionManager) {
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void requiresNew(Runnable work) {
        requiresNew.executeWithoutResult(status -> work.run());
    }
}
