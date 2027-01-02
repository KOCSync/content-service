package com.influencer.content.infra.persistence.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.influencer.content.core.application.port.in.ManageCampaignAttributionUseCase;
import com.influencer.content.core.application.port.out.CampaignInternalStatusPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.service.CampaignOpenGuard;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.infra.persistence.entity.*;
import com.influencer.content.infra.persistence.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

@Service
public class CampaignAttributionService implements ManageCampaignAttributionUseCase {
    private final CampaignOrderJpaRepository orders;
    private final CampaignCouponJpaRepository coupons;
    private final CampaignKocCostJpaRepository costs;
    private final BusinessWebhookConfigJpaRepository webhookConfigs;
    private final PostPerformanceSnapshotJpaRepository snapshots;
    private final ContentAuditLogPort audit;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final String masterKey;
    /** Campaign đã dừng (CANCELLED): chặn nhập đơn hàng (CSV, webhook) và chi phí KOC (422); COMPLETED vẫn nhận. */
    private final CampaignOpenGuard campaignGuard;
    /** Webhook không có JWT người dùng: đọc trạng thái qua /internal của campaign-service (internal secret). */
    private final CampaignOpenGuard webhookGuard;
    private final SecureRandom random = new SecureRandom();

    public CampaignAttributionService(CampaignOrderJpaRepository orders, CampaignCouponJpaRepository coupons,
            CampaignKocCostJpaRepository costs, BusinessWebhookConfigJpaRepository webhookConfigs,
            PostPerformanceSnapshotJpaRepository snapshots, ContentAuditLogPort audit, ObjectMapper mapper,
            Clock clock, @Value("${app.webhook.master-key:}") String masterKey, CampaignOpenGuard campaignGuard,
            CampaignInternalStatusPort internalStatuses) {
        this.campaignGuard=Objects.requireNonNull(campaignGuard,"campaignGuard");
        Objects.requireNonNull(internalStatuses,"internalStatuses");
        // campaign_id do hệ thống bên ngoài gửi: campaign-service báo không có campaign này → 400, không phải 503.
        this.webhookGuard=new CampaignOpenGuard(id->internalStatuses.findStatus(id)
                .orElseThrow(()->new BadRequestException("campaign_id không tồn tại")));
        this.orders=orders; this.coupons=coupons; this.costs=costs; this.webhookConfigs=webhookConfigs;
        this.snapshots=snapshots; this.audit=audit; this.mapper=mapper; this.clock=clock; this.masterKey=masterKey;
    }

    @Override
    public ImportBatchResult importOrders(UUID businessId, UUID campaignId, List<OrderInput> input, String source) {
        return importOrders(businessId, campaignId, input, source, campaignGuard);
    }

    private ImportBatchResult importOrders(UUID businessId, UUID campaignId, List<OrderInput> input, String source,
            CampaignOpenGuard guard) {
        requireBusiness(businessId); if (campaignId==null) throw new BadRequestException("campaignId là bắt buộc");
        if (input==null || input.isEmpty()) throw new BadRequestException("Không có đơn hàng");
        if (input.size()>10_000) throw new BadRequestException("Tối đa 10.000 dòng mỗi lần import");
        guard.assertNotStopped(campaignId);
        List<OrderImportResult> result=new ArrayList<>(); int imported=0, duplicates=0, errors=0;
        for(int i=0;i<input.size();i++) {
            try { var one=importOne(businessId,campaignId,input.get(i),source,i+2); result.add(one);
                if("IMPORTED".equals(one.status())) imported++; else duplicates++;
            } catch(RuntimeException e) { errors++; result.add(new OrderImportResult(i+2,
                    input.get(i)==null?null:input.get(i).orderRef(),"ERROR",null,null,e.getMessage())); }
        }
        audit.append(ContentAuditLog.append(businessId,null,"CAMPAIGN_ORDER",campaignId,
                ContentAuditEventType.ORDER_IMPORTED,null,null,businessId,
                ContentAuditLog.json("source",source,"imported",imported,"duplicates",duplicates,"errors",errors),clock.instant()));
        return new ImportBatchResult(input.size(),imported,duplicates,errors,List.copyOf(result));
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW)
    protected OrderImportResult importOne(UUID businessId, UUID campaignId, OrderInput in, String source, int line) {
        if(in==null) throw new BadRequestException("Dòng rỗng");
        String ref=in.orderRef()==null?"":in.orderRef().trim();
        if(ref.isEmpty() || ref.length()>120) throw new BadRequestException("order_ref không hợp lệ");
        if(orders.existsByBusinessIdAndOrderRef(businessId,ref)) return new OrderImportResult(line,ref,"DUPLICATE",null,null,null);
        BigDecimal amount=in.amount();
        if(amount==null || amount.signum()<=0 || amount.scale()>2) throw new BadRequestException("amount phải > 0 và tối đa 2 chữ số thập phân");
        if(in.orderedAt()==null) throw new BadRequestException("ordered_at phải là ISO-8601");
        String code=in.couponCode()==null?null:in.couponCode().trim().toUpperCase(Locale.ROOT);
        if(code!=null && code.isEmpty()) code=null;
        var coupon=code==null?Optional.<CampaignCouponJpaEntity>empty():coupons.findByBusinessIdAndCampaignIdAndCode(businessId,campaignId,code);
        String status=coupon.isPresent()?"ATTRIBUTED":"UNATTRIBUTED"; Instant now=clock.instant();
        try { orders.saveAndFlush(CampaignOrderJpaEntity.create(businessId,campaignId,ref,code,
                coupon.map(c->c.toDomain().id()).orElse(null),coupon.map(CampaignCouponJpaEntity::getKocId).orElse(null),
                amount,in.orderedAt(),status,source==null?"CSV":source,now));
        } catch(DataIntegrityViolationException race) { return new OrderImportResult(line,ref,"DUPLICATE",null,null,null); }
        return new OrderImportResult(line,ref,"IMPORTED",status,coupon.map(CampaignCouponJpaEntity::getKocId).orElse(null),null);
    }

    @Override
    public OrderImportResult importWebhook(UUID businessId,String timestamp,String signature,byte[] body) {
        requireBusiness(businessId); verifySignature(businessId,timestamp,signature,body);
        WebhookPayload p;
        try { p=mapper.readValue(body,WebhookPayload.class); }
        catch(Exception e){throw new BadRequestException("JSON webhook không hợp lệ");}
        if(p==null) throw new BadRequestException("JSON webhook không hợp lệ");
        // Ngoài try: lỗi campaign đã dừng (422) / không đọc được trạng thái (503) không bị đổi thành 400.
        var batch=importOrders(businessId,p.campaignId(),List.of(new OrderInput(p.orderRef(),p.couponCode(),p.amount(),p.orderedAt())),"WEBHOOK",webhookGuard);
        return batch.results().getFirst();
    }
    private record WebhookPayload(@JsonProperty("campaign_id") UUID campaignId,
            @JsonProperty("order_ref") String orderRef, @JsonProperty("coupon_code") String couponCode,
            BigDecimal amount, @JsonProperty("ordered_at") Instant orderedAt){}

    @Override @Transactional
    public WebhookSecretResult rotateWebhookSecret(UUID businessId) {
        requireBusiness(businessId); byte[] secret=new byte[32]; random.nextBytes(secret);
        String plain=Base64.getUrlEncoder().withoutPadding().encodeToString(secret); Instant now=clock.instant();
        var e=webhookConfigs.findById(businessId).orElseGet(BusinessWebhookConfigJpaEntity::new);
        if(e.createdAt==null)e.createdAt=now; e.businessId=businessId; e.encryptedSecret=encrypt(plain); e.updatedAt=now;
        webhookConfigs.save(e); audit.append(ContentAuditLog.append(businessId,null,"WEBHOOK_CONFIG",businessId,
                ContentAuditEventType.WEBHOOK_SECRET_ROTATED,null,null,businessId,null,now));
        return new WebhookSecretResult(businessId,plain,now);
    }

    @Override @Transactional
    public CostResult upsertCost(UUID businessId,UUID campaignId,UUID kocId,BigDecimal payment,BigDecimal sample) {
        requireBusiness(businessId); if(campaignId==null||kocId==null)throw new BadRequestException("campaignId và kocId là bắt buộc");
        campaignGuard.assertNotStopped(campaignId);
        payment=money(payment); sample=money(sample); Instant now=clock.instant();
        var e=costs.findByBusinessIdAndCampaignIdAndKocId(businessId,campaignId,kocId).orElseGet(CampaignKocCostJpaEntity::new);
        if(e.id==null){e.id=UUID.randomUUID();e.createdAt=now;} e.businessId=businessId;e.campaignId=campaignId;e.kocId=kocId;
        e.kocPaymentCost=payment;e.sampleCost=sample;e.currency="VND";e.updatedAt=now;costs.save(e);
        audit.append(ContentAuditLog.append(businessId,kocId,"CAMPAIGN_KOC_COST",e.id,ContentAuditEventType.CAMPAIGN_COST_UPDATED,
                null,null,businessId,ContentAuditLog.json("campaignId",campaignId),now));
        return new CostResult(campaignId,kocId,payment,sample,"VND");
    }

    @Override @Transactional(readOnly=true)
    public CampaignRoi report(UUID businessId,UUID campaignId) {
        if(campaignId==null)throw new BadRequestException("campaignId là bắt buộc");
        var os=businessId==null?orders.findByCampaignId(campaignId):orders.findByBusinessIdAndCampaignId(businessId,campaignId);
        var cs=businessId==null?costs.findByCampaignId(campaignId):costs.findByBusinessIdAndCampaignId(businessId,campaignId);
        BigDecimal attributed=sumOrders(os,"ATTRIBUTED",null), unattributed=sumOrders(os,"UNATTRIBUTED",null);
        BigDecimal totalCost=cs.stream().map(c->c.kocPaymentCost.add(c.sampleCost)).reduce(BigDecimal.ZERO,BigDecimal::add);
        Set<UUID> ids=new LinkedHashSet<>(); os.stream().map(o->o.kocId).filter(Objects::nonNull).forEach(ids::add); cs.forEach(c->ids.add(c.kocId));
        (businessId==null?coupons.findByCampaignIdOrderByCreatedAtAsc(campaignId):coupons.findByBusinessIdAndCampaignIdOrderByCreatedAtAsc(businessId,campaignId))
                .forEach(c->ids.add(c.getKocId()));
        var allSnapshots=snapshots.findByCampaignIdOrderByCheckedAtDesc(campaignId);
        List<KocRoi> kocs=ids.stream().map(k->{BigDecimal revenue=sumOrders(os,"ATTRIBUTED",k);
            BigDecimal cost=cs.stream().filter(c->k.equals(c.kocId)).map(c->c.kocPaymentCost.add(c.sampleCost)).reduce(BigDecimal.ZERO,BigDecimal::add);
            var latest=allSnapshots.stream().filter(s->k.equals(s.getKocId())).collect(java.util.stream.Collectors.toMap(
                    PostPerformanceSnapshotJpaEntity::getPostId,s->s,(a,b)->a,LinkedHashMap::new)).values().stream()
                    .map(s->new Metrics(s.getPostId(),s.getViewCount(),s.getLikeCount(),s.getCommentCount(),s.getShareCount(),
                            s.getAnomalyStatus().name(),s.getAnomalyReasons()==null?List.of():List.of(s.getAnomalyReasons().split(",")),
                            s.getCheckedAt().toInstant(ZoneOffset.UTC))).toList();
            long flags=allSnapshots.stream().filter(s->k.equals(s.getKocId())&&s.getAnomalyStatus()==com.influencer.content.core.domain.model.PostPerformanceSnapshot.AnomalyStatus.REVIEW).count();
            long views=latest.stream().mapToLong(m->m.views()==null?0:m.views()).sum();
            long interactions=latest.stream().mapToLong(m->(m.likes()==null?0:m.likes())+(m.comments()==null?0:m.comments())+(m.shares()==null?0:m.shares())).sum();
            return new KocRoi(k,revenue,os.stream().filter(o->k.equals(o.kocId)&&"ATTRIBUTED".equals(o.attributionStatus)).count(),cost,roi(revenue,cost),views,interactions,latest,flags);
        }).toList();
        return new CampaignRoi(campaignId,attributed,unattributed,os.stream().filter(o->"ATTRIBUTED".equals(o.attributionStatus)).count(),
                os.stream().filter(o->"UNATTRIBUTED".equals(o.attributionStatus)).count(),totalCost,roi(attributed,totalCost),"VND",kocs);
    }

    private BigDecimal sumOrders(List<CampaignOrderJpaEntity> os,String status,UUID koc){return os.stream().filter(o->status.equals(o.attributionStatus)&&(koc==null||koc.equals(o.kocId))).map(o->o.amount).reduce(BigDecimal.ZERO,BigDecimal::add);}
    private BigDecimal roi(BigDecimal revenue,BigDecimal cost){return cost.signum()==0?null:revenue.subtract(cost).divide(cost,6,RoundingMode.HALF_UP);}
    private BigDecimal money(BigDecimal v){if(v==null)return BigDecimal.ZERO.setScale(2);if(v.signum()<0||v.scale()>2)throw new BadRequestException("Chi phí phải >= 0 và tối đa 2 chữ số thập phân");return v;}
    private void requireBusiness(UUID id){if(id==null)throw new OperationNotPermittedException("Business tenant là bắt buộc");}

    private void verifySignature(UUID businessId,String timestamp,String signature,byte[] body){
        try{long epoch=Long.parseLong(timestamp);Instant sent=Instant.ofEpochSecond(epoch);
            if(Duration.between(sent,clock.instant()).abs().compareTo(Duration.ofMinutes(5))>0)throw new OperationNotPermittedException("Webhook timestamp đã hết hạn");
            String secret=decrypt(webhookConfigs.findById(businessId).orElseThrow(()->new OperationNotPermittedException("Webhook chưa được cấu hình")).encryptedSecret);
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));mac.update((byte)'.');byte[] expected=mac.doFinal(body);
            byte[] supplied=HexFormat.of().parseHex(signature==null?"":signature.trim());
            if(!MessageDigest.isEqual(expected,supplied))throw new OperationNotPermittedException("Webhook signature không hợp lệ");
        }catch(OperationNotPermittedException e){throw e;}catch(Exception e){throw new OperationNotPermittedException("Webhook signature không hợp lệ");}}
    private SecretKeySpec key(){try{if(masterKey==null||masterKey.isBlank())throw new OperationNotPermittedException("CONTENT_WEBHOOK_MASTER_KEY chưa được cấu hình");
        byte[] decoded;try{decoded=Base64.getDecoder().decode(masterKey);}catch(IllegalArgumentException e){decoded=masterKey.getBytes(StandardCharsets.UTF_8);}
        return new SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(decoded),"AES");}catch(GeneralSecurityException e){throw new IllegalStateException(e);}}
    private String encrypt(String plain){try{byte[] iv=new byte[12];random.nextBytes(iv);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(),new GCMParameterSpec(128,iv));byte[] enc=c.doFinal(plain.getBytes(StandardCharsets.UTF_8));byte[] all=new byte[iv.length+enc.length];System.arraycopy(iv,0,all,0,iv.length);System.arraycopy(enc,0,all,iv.length,enc.length);return Base64.getEncoder().encodeToString(all);}catch(GeneralSecurityException e){throw new IllegalStateException(e);}}
    private String decrypt(String value){try{byte[] all=Base64.getDecoder().decode(value),iv=Arrays.copyOfRange(all,0,12),enc=Arrays.copyOfRange(all,12,all.length);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));return new String(c.doFinal(enc),StandardCharsets.UTF_8);}catch(GeneralSecurityException e){throw new OperationNotPermittedException("Không thể giải mã webhook secret");}}
}
