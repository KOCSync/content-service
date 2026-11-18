package com.influencer.content.api.web;
import com.influencer.content.core.application.port.in.ManageCampaignAttributionUseCase;
import org.springframework.web.bind.annotation.*; import java.nio.charset.StandardCharsets; import java.util.UUID;
@RestController
public class OrderWebhookController {
 private final ManageCampaignAttributionUseCase useCase; public OrderWebhookController(ManageCampaignAttributionUseCase useCase){this.useCase=useCase;}
 @PostMapping(value="/api/v1/webhooks/orders",consumes="application/json")
 public ManageCampaignAttributionUseCase.OrderImportResult receive(@RequestHeader("X-Business-Id") UUID businessId,
   @RequestHeader("X-Timestamp") String timestamp,@RequestHeader("X-Signature") String signature,@RequestBody byte[] rawBody){
   return useCase.importWebhook(businessId,timestamp,signature,rawBody);
 }
}
