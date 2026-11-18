package com.influencer.content.infra.persistence.repository;
import com.influencer.content.infra.persistence.entity.BusinessWebhookConfigJpaEntity; import org.springframework.data.jpa.repository.JpaRepository; import java.util.UUID;
public interface BusinessWebhookConfigJpaRepository extends JpaRepository<BusinessWebhookConfigJpaEntity,UUID> {}
