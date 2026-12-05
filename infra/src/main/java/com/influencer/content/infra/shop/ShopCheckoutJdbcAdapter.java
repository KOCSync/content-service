package com.influencer.content.infra.shop;

import com.influencer.content.core.application.port.out.ShopCheckoutPort;
import com.influencer.content.core.domain.model.ShopOrder.Status;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ShopCheckoutJdbcAdapter implements ShopCheckoutPort {
    private final JdbcTemplate jdbc;

    public ShopCheckoutJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Link getOrCreateLink(UUID campaignId, UUID productId, UUID kocId, UUID id, String tokenHash) {
        jdbc.update("""
                INSERT INTO campaign_shop_links(id,campaign_id,product_id,koc_id,token_hash)
                VALUES (?,?,?,?,?)
                ON CONFLICT (campaign_id,koc_id) WHERE revoked_at IS NULL DO NOTHING
                """, id, campaignId, productId, kocId, tokenHash);
        return jdbc.queryForObject("""
                SELECT id,koc_id FROM campaign_shop_links
                WHERE campaign_id=? AND product_id=? AND koc_id=? AND revoked_at IS NULL
                """, (rs, n) -> new Link(uuid(rs, "id"), uuid(rs, "koc_id")), campaignId, productId, kocId);
    }

    @Override
    public Optional<Link> findLink(UUID campaignId, UUID productId, String tokenHash) {
        return jdbc.query("""
                SELECT id,koc_id FROM campaign_shop_links
                WHERE campaign_id=? AND product_id=? AND token_hash=? AND revoked_at IS NULL
                """, (rs, n) -> new Link(uuid(rs, "id"), uuid(rs, "koc_id")), campaignId, productId, tokenHash)
                .stream().findFirst();
    }

    @Override
    public void ensureCoupon(UUID businessId, UUID campaignId, UUID kocId) {
        UUID id = UUID.randomUUID();
        String code = "SHOP-" + id.toString().replace("-", "").toUpperCase(java.util.Locale.ROOT);
        jdbc.update("""
                INSERT INTO campaign_coupons(id,business_id,campaign_id,koc_id,code,created_at,updated_at)
                VALUES (?,?,?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                ON CONFLICT (campaign_id,koc_id) DO NOTHING
                """, id, businessId, campaignId, kocId, code);
    }

    @Override
    public Optional<UUID> findCouponKoc(UUID businessId, UUID campaignId, String code) {
        return jdbc.query("""
                SELECT c.koc_id FROM campaign_coupons c JOIN campaign_shop_links l
                    ON l.campaign_id=c.campaign_id AND l.koc_id=c.koc_id AND l.revoked_at IS NULL
                WHERE c.business_id=? AND c.campaign_id=? AND c.code=?
                """,
                (rs, n) -> uuid(rs, "koc_id"), businessId, campaignId, code).stream().findFirst();
    }

    @Override
    public Optional<Order> findOrder(UUID campaignId, UUID id) {
        return jdbc.query("SELECT * FROM campaign_shop_orders WHERE campaign_id=? AND id=?",
                this::readOrder, campaignId, id).stream().findFirst();
    }

    @Override
    public void insert(Order order) {
        jdbc.update("""
                INSERT INTO campaign_shop_orders(id,order_code,campaign_id,product_id,business_id,koc_id,link_id,
                    product_name,quantity,unit_price_vnd,commission_rate,customer_name,customer_phone,delivery_address,
                    coupon_code,discount_vnd,attributed_by,created_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, order.id(), order.receipt().orderCode(), order.campaignId(), order.productId(), order.businessId(),
                order.kocId(), order.linkId(), order.productName(), order.quantity(), order.unitPrice(),
                order.commissionRate(), order.delivery().name(), order.delivery().phone(), order.delivery().address(),
                order.coupon(), order.receipt().price().discount(), order.source(), java.sql.Timestamp.from(order.createdAt()));
    }

    @Override
    public List<Order> listOrders(UUID businessId, UUID campaignId, int page) {
        return jdbc.query("""
                SELECT * FROM campaign_shop_orders WHERE business_id=? AND campaign_id=?
                ORDER BY created_at DESC,id DESC LIMIT 20 OFFSET ?
                """, this::readOrder, businessId, campaignId, page * 20L);
    }

    @Override
    public boolean transition(UUID businessId, UUID campaignId, UUID id, Status previous, Status next) {
        return jdbc.update("""
                UPDATE campaign_shop_orders SET status=?,updated_at=CURRENT_TIMESTAMP,
                    completed_at=CASE WHEN ?='COMPLETED' THEN CURRENT_TIMESTAMP ELSE NULL END
                WHERE business_id=? AND campaign_id=? AND id=? AND status=?
                """, next.name(), next.name(), businessId, campaignId, id, previous.name()) == 1;
    }

    @Override
    public Sales sales(UUID campaignId, UUID kocId) {
        return jdbc.queryForObject("""
                SELECT count(*) AS orders,coalesce(sum(quantity),0) AS units,
                    coalesce(sum(net),0) AS revenue,coalesce(sum(round(net*commission_rate/100))
                        FILTER (WHERE koc_id IS NOT NULL),0) AS commission
                FROM (SELECT quantity,unit_price_vnd::numeric*quantity-discount_vnd AS net,commission_rate,koc_id
                      FROM campaign_shop_orders WHERE campaign_id=? AND (CAST(? AS uuid) IS NULL OR koc_id=?)
                        AND status='COMPLETED') completed
                """, (rs, n) -> new Sales(rs.getLong("orders"), rs.getLong("units"),
                rs.getBigDecimal("revenue"), rs.getBigDecimal("commission")), campaignId, kocId, kocId);
    }

    private Order readOrder(ResultSet rs, int rowNumber) throws SQLException {
        int quantity = rs.getInt("quantity");
        long unitPrice = rs.getLong("unit_price_vnd");
        BigDecimal subtotal = BigDecimal.valueOf(unitPrice).multiply(BigDecimal.valueOf(quantity));
        BigDecimal discount = rs.getBigDecimal("discount_vnd");
        return new Order(uuid(rs, "id"), uuid(rs, "campaign_id"), uuid(rs, "business_id"), uuid(rs, "product_id"),
                uuid(rs, "koc_id"), uuid(rs, "link_id"), rs.getString("product_name"), quantity, unitPrice,
                rs.getBigDecimal("commission_rate"), rs.getString("coupon_code"), rs.getString("attributed_by"),
                new Delivery(rs.getString("customer_name"), rs.getString("customer_phone"), rs.getString("delivery_address")),
                new Receipt(rs.getString("order_code"), new Price(subtotal, discount, subtotal.subtract(discount))),
                Status.valueOf(rs.getString("status")), rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }

    private static UUID uuid(ResultSet rs, String field) throws SQLException {
        return rs.getObject(field, UUID.class);
    }
}
