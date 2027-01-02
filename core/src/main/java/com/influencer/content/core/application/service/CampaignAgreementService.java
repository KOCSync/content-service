package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageCampaignAgreementUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ObligationRepositoryPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.KocAgreement;
import com.influencer.content.core.domain.model.KocCampaignTerm;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.CampaignCoupon;

import java.time.Clock;
import java.util.UUID;
import java.util.List;
import java.security.SecureRandom;

/**
 * BIZ-12 — service quản lý KOC agreement + cung cấp gate assertJoined
 * cho các service khác (ShipmentService, DraftService, PostService).
 */
public class CampaignAgreementService implements ManageCampaignAgreementUseCase {

    private final CampaignAgreementPort port;
    private final KocResolvePort kocResolve;
    private final ContentAuditLogPort auditLog;
    private final ObligationRepositoryPort obligations;
    private final Clock clock;
    private final CampaignOpenGuard campaignGuard;

    /** Chỉ dùng trong test: không kiểm trạng thái campaign. Bean chạy thật dùng constructor có guard. */
    public CampaignAgreementService(CampaignAgreementPort port, KocResolvePort kocResolve,
                                    ContentAuditLogPort auditLog,
                                    ObligationRepositoryPort obligations, Clock clock) {
        this(port, kocResolve, auditLog, obligations, clock, CampaignOpenGuard.UNCHECKED);
    }

    /** Campaign đã dừng / kết thúc: chặn tạo điều khoản, KOC xác nhận điều khoản và sinh coupon bù (422). */
    public CampaignAgreementService(CampaignAgreementPort port, KocResolvePort kocResolve,
                                    ContentAuditLogPort auditLog,
                                    ObligationRepositoryPort obligations, Clock clock,
                                    CampaignOpenGuard campaignGuard) {
        this.campaignGuard = java.util.Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.port = port;
        this.kocResolve = kocResolve;
        this.auditLog = auditLog;
        this.obligations = obligations;
        this.clock = clock;
    }

    @Override
    public KocCampaignTerm createLatestTerm(UUID businessId, ConfirmTermsCommand command) {
        if (businessId == null) {
            throw new OperationNotPermittedException("Chỉ business mới tạo được điều khoản");
        }
        campaignGuard.assertOpen(command.campaignId());
        KocCampaignTerm term = port.saveTerm(KocCampaignTerm.create(
                command.campaignId(), businessId, command.termsVersion(), command.termsContent(),
                command.requiredPosts(), command.campaignDurationDays(), clock.instant()));
        auditLog.append(ContentAuditLog.append(businessId, null,
                ContentAuditLog.ENTITY_TERM, term.getId(),
                ContentAuditEventType.TERM_CREATED, null, null, businessId,
                ContentAuditLog.json("campaignId", command.campaignId(),
                        "version", command.termsVersion()),
                clock.instant()));
        return term;
    }

    @Override
    public ConfirmTermsResult confirmTerms(UUID callerUserId, UUID campaignId) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        campaignGuard.assertOpen(campaignId);
        KocCampaignTerm term = port.findLatestTerm(campaignId)
                .orElseGet(() -> port.saveTerm(KocCampaignTerm.create(
                        campaignId, "v1", "Điều khoản mặc định (tạo tự động)", clock.instant())));
        KocAgreement agreement = port.findAgreement(campaignId,kocId).orElseGet(() ->
                port.saveAgreement(KocAgreement.confirm(campaignId, kocId, term.getId(), clock.instant())));
        auditLog.append(ContentAuditLog.append(null, kocId,
                ContentAuditLog.ENTITY_AGREEMENT, agreement.getId(),
                ContentAuditEventType.AGREEMENT_CONFIRMED, null, "CONFIRMED", callerUserId,
                ContentAuditLog.json("campaignId", campaignId),
                clock.instant()));
        // F15: tạo obligation cho campaign không mẫu (nếu chưa có) — deadline = confirmedAt + days.
        if (obligations.findByCampaignIdAndKocId(campaignId, kocId).isEmpty()) {
            obligations.save(PublishingObligation.createWithoutShipment(campaignId, kocId,
                    term.getBusinessId(), term.getRequiredPosts(), term.getCampaignDurationDays(),
                    clock.instant()));
        }
        CampaignCoupon coupon = term.getBusinessId() == null ? null : ensureCoupon(
                term.getBusinessId(), campaignId, kocId);
        return new ConfirmTermsResult(agreement, coupon);
    }

    @Override
    public CampaignCoupon couponOf(UUID callerUserId, UUID campaignId) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        return port.findCoupon(campaignId, kocId).orElseThrow(() ->
                new OperationNotPermittedException("Chưa có coupon cho campaign này"));
    }

    @Override
    public List<CampaignCoupon> listCoupons(UUID businessId, UUID campaignId) {
        return port.findCoupons(businessId, campaignId);
    }

    @Override
    public List<CampaignCoupon> backfillCoupons(UUID businessId, UUID campaignId) {
        if (businessId == null) throw new OperationNotPermittedException("Business là bắt buộc");
        campaignGuard.assertOpen(campaignId);
        return port.findAgreements(campaignId).stream()
                .map(a -> ensureCoupon(businessId, campaignId, a.getKocId())).toList();
    }

    private CampaignCoupon ensureCoupon(UUID businessId, UUID campaignId, UUID kocId) {
        return port.findCoupon(campaignId, kocId).orElseGet(() -> {
            String campaignShort = campaignId.toString().replace("-", "").substring(0, 6).toUpperCase();
            String kocShort = kocId.toString().replace("-", "").substring(0, 6).toUpperCase();
            SecureRandom random = new SecureRandom();
            for (int attempt = 0; attempt < 8; attempt++) {
                String suffix = String.format("%04X", random.nextInt(65536));
                try {
                    CampaignCoupon saved = port.saveCoupon(CampaignCoupon.create(campaignId, kocId,
                            businessId, "MOC-" + campaignShort + "-" + kocShort + "-" + suffix,
                            clock.instant()));
                    auditLog.append(ContentAuditLog.append(businessId, kocId, "CAMPAIGN_COUPON",
                            saved.id(), ContentAuditEventType.COUPON_CREATED, null, null, null,
                            ContentAuditLog.json("campaignId", campaignId, "code", saved.code()), clock.instant()));
                    return saved;
                } catch (RuntimeException collision) {
                    CampaignCoupon concurrent = port.findCoupon(campaignId, kocId).orElse(null);
                    if (concurrent != null) return concurrent;
                    if (attempt == 7) throw collision;
                }
            }
            throw new IllegalStateException("Không thể sinh coupon duy nhất");
        });
    }

    @Override
    public void assertJoined(UUID campaignId, UUID kocId) {
        if (!port.existsJoined(campaignId, kocId)) {
            throw new OperationNotPermittedException(
                    "BIZ-12: KOC chưa xác nhận điều khoản campaign, không thể thực hiện thao tác này");
        }
    }
}
