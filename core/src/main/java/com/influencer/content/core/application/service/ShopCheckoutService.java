package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.application.port.out.ShopCheckoutPort.*;
import com.influencer.content.core.application.port.out.ShopProductRepositoryPort.Product;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.model.ShopDiscount;
import com.influencer.content.core.domain.model.ShopOrder.Status;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class ShopCheckoutService {
    public record PublicProduct(String name, String imageUrl, long priceVnd) {}
    public record Promotion(String path, String couponCode, BigDecimal discountRate) {}
    private record PricedOrder(Price price, UUID kocId, UUID linkId, String coupon, String source) {}

    private final ShopProductRepositoryPort products;
    private final ShopCheckoutPort checkout;
    private final CampaignOwnerPort owners;
    private final CampaignAgreementPort agreements;
    private final KocResolvePort kocs;
    private final ShopParticipantPort participants;
    private final BatchTransactionPort transactions;
    private final Clock clock;

    public ShopCheckoutService(ShopProductRepositoryPort products, ShopCheckoutPort checkout,
                               CampaignOwnerPort owners, CampaignAgreementPort agreements, KocResolvePort kocs,
                               ShopParticipantPort participants, BatchTransactionPort transactions, Clock clock) {
        this.products = products;
        this.checkout = checkout;
        this.owners = owners;
        this.agreements = agreements;
        this.kocs = kocs;
        this.participants = participants;
        this.transactions = transactions;
        this.clock = clock;
    }

    public PublicProduct storefront(UUID campaignId) {
        Product product = active(campaignId, false);
        return new PublicProduct(product.name(), product.imageUrl(), product.priceVnd());
    }

    public Promotion promotion(UUID userId, UUID campaignId, UUID workspaceId) {
        UUID koc = participant(userId, campaignId);
        participants.requireConfirmedWorkspace(workspaceId, campaignId, koc);
        return transactions.requiresNewResult(() -> {
            Product product = active(campaignId, true);
            checkout.ensureCoupon(product.businessId(), campaignId, koc);
            var coupon = agreements.findCoupon(campaignId, koc)
                    .filter(value -> product.businessId().equals(value.businessId()))
                    .orElseThrow(() -> new ConflictException("Mã KOC chưa sẵn sàng"));
            UUID id = UUID.randomUUID();
            var link = checkout.getOrCreateLink(campaignId, product.id(), koc, id, hash(id.toString()));
            return new Promotion("/shop/" + campaignId + "?ref=" + link.id(), coupon.code(), product.discountRate());
        });
    }

    public Price quote(UUID campaignId, int quantity, String coupon, String ref) {
        return price(active(campaignId, false), quantity, coupon, ref).price();
    }

    public Receipt place(UUID campaignId, UUID requestId, int quantity, String coupon, String ref,
                         BigDecimal expectedTotal, Delivery delivery) {
        return transactions.requiresNewResult(() -> {
            // Lock the campaign product to serialize price changes and retries of this checkout.
            Product product = products.findByCampaignForUpdate(campaignId)
                    .orElseThrow(() -> new PostNotFoundException("Không tìm thấy sản phẩm"));
            var existing = checkout.findOrder(campaignId, requestId);
            if (existing.isPresent()) {
                Order prior = existing.get();
                if (prior.quantity() != quantity || !prior.delivery().equals(delivery)
                        || !java.util.Objects.equals(prior.coupon(), normalize(coupon))
                        || prior.receipt().price().total().compareTo(expectedTotal) != 0) {
                    throw new ConflictException("Yêu cầu đặt hàng đã được sử dụng");
                }
                return prior.receipt();
            }
            requireActive(product);
            PricedOrder priced = price(product, quantity, coupon, ref);
            if (priced.price().total().compareTo(expectedTotal) != 0) {
                throw new ConflictException("Giá đã thay đổi. Vui lòng kiểm tra lại tổng tiền");
            }
            var receipt = new Receipt("SHOP-" + requestId.toString().replace("-", "").toUpperCase(Locale.ROOT),
                    priced.price());
            checkout.insert(new Order(requestId, campaignId, product.businessId(), product.id(), priced.kocId(),
                    priced.linkId(), product.name(), quantity, product.priceVnd(), product.commissionRate(),
                    priced.coupon(), priced.source(), delivery, receipt, Status.NEW, clock.instant()));
            return receipt;
        });
    }

    public List<Order> list(UUID businessId, UUID campaignId, int page) {
        requireOwner(businessId, campaignId);
        return checkout.listOrders(businessId, campaignId, page);
    }

    public void changeStatus(UUID businessId, UUID campaignId, UUID orderId, Status next) {
        requireOwner(businessId, campaignId);
        Order order = checkout.findOrder(campaignId, orderId).filter(value -> businessId.equals(value.businessId()))
                .orElseThrow(() -> new PostNotFoundException("Không tìm thấy đơn"));
        if (order.status() == next) return;
        if (!com.influencer.content.core.domain.model.ShopOrder.canTransition(order.status(), next)
                || !checkout.transition(businessId, campaignId, orderId, order.status(), next)) {
            throw new ConflictException("Trạng thái đơn đã thay đổi hoặc không hợp lệ");
        }
    }

    public Sales sales(UUID userId, UUID campaignId) {
        return checkout.sales(campaignId, participant(userId, campaignId));
    }

    public Sales campaignSales(UUID businessId, UUID campaignId) {
        requireOwner(businessId, campaignId);
        return checkout.sales(campaignId, null);
    }

    private PricedOrder price(Product product, int quantity, String coupon, String ref) {
        if (quantity < 1 || quantity > 100) throw new BadRequestException("Số lượng phải từ 1 đến 100");
        BigDecimal subtotal = BigDecimal.valueOf(product.priceVnd()).multiply(BigDecimal.valueOf(quantity));
        String code = normalize(coupon);
        if (code != null) {
            UUID koc = checkoutCouponKoc(product, code);
            BigDecimal discount = new ShopDiscount(product.discountRate(), null, null, true)
                    .discountFor(product.priceVnd(), quantity, clock.instant()).min(subtotal.subtract(BigDecimal.ONE));
            return new PricedOrder(new Price(subtotal, discount, subtotal.subtract(discount)), koc, null, code, "COUPON");
        }
        Price price = new Price(subtotal, BigDecimal.ZERO, subtotal);
        var link = ref == null || ref.length() != 36 ? java.util.Optional.<Link>empty()
                : checkout.findLink(product.campaignId(), product.id(), hash(ref))
                        .filter(value -> agreements.existsJoined(product.campaignId(), value.kocId()));
        return link.map(value -> new PricedOrder(price, value.kocId(), value.id(), null, "LINK"))
                .orElseGet(() -> new PricedOrder(price, null, null, null, "NONE"));
    }

    private UUID checkoutCouponKoc(Product product, String code) {
        if (product.discountRate().signum() > 0 && code.length() <= 80) {
            var coupon = checkout.findCouponKoc(product.businessId(), product.campaignId(), code);
            if (coupon.isPresent() && agreements.existsJoined(product.campaignId(), coupon.get())) return coupon.get();
        }
        throw new BadRequestException("Mã giảm giá không áp dụng cho sản phẩm này");
    }

    private Product active(UUID campaignId, boolean lock) {
        return (lock ? products.findByCampaignForUpdate(campaignId) : products.findByCampaign(campaignId))
                .filter(Product::active).orElseThrow(() -> new PostNotFoundException("Sản phẩm chưa mở bán"));
    }

    private void requireActive(Product product) {
        if (!product.active()) throw new PostNotFoundException("Sản phẩm chưa mở bán");
    }

    private UUID participant(UUID userId, UUID campaignId) {
        UUID koc = kocs.resolveKocId(userId);
        if (koc == null || !agreements.existsJoined(campaignId, koc)) {
            throw new OperationNotPermittedException("Bạn chưa xác nhận tham gia chiến dịch");
        }
        return koc;
    }

    private void requireOwner(UUID businessId, UUID campaignId) {
        if (businessId == null || !businessId.equals(owners.requireBusinessId(campaignId))) {
            throw new OperationNotPermittedException("Chỉ chủ chiến dịch được quản lý đơn");
        }
    }

    private static String normalize(String code) {
        return code == null || code.isBlank() ? null : code.strip().toUpperCase(Locale.ROOT);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
