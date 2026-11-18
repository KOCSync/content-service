package com.influencer.content.infra.persistence.entity;
import jakarta.persistence.*; import java.time.Instant; import java.util.UUID;
@Entity @Table(name="business_webhook_configs")
public class BusinessWebhookConfigJpaEntity {
 @Id @Column(name="business_id") public UUID businessId;
 @Column(name="encrypted_secret",nullable=false,columnDefinition="text") public String encryptedSecret;
 @Column(name="created_at",nullable=false) public Instant createdAt; @Column(name="updated_at",nullable=false) public Instant updatedAt;
 public BusinessWebhookConfigJpaEntity() {}
}
