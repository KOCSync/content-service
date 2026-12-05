package com.influencer.content.infra.shop;

import com.influencer.content.core.application.port.out.ShopProductRepositoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class ShopProductJdbcAdapter implements ShopProductRepositoryPort {
    private final JdbcTemplate jdbc;
    public ShopProductJdbcAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Product save(Product product) {
        return jdbc.queryForObject("""
                INSERT INTO campaign_shop_products(id,campaign_id,business_id,name,image_url,price_vnd,commission_rate,active,discount_rate)
                VALUES (?,?,?,?,?,?,?,?,?)
                ON CONFLICT (campaign_id) DO UPDATE SET name=EXCLUDED.name,image_url=EXCLUDED.image_url,
                price_vnd=EXCLUDED.price_vnd,commission_rate=EXCLUDED.commission_rate,active=EXCLUDED.active,
                discount_rate=EXCLUDED.discount_rate,updated_at=CURRENT_TIMESTAMP
                WHERE campaign_shop_products.business_id=EXCLUDED.business_id
                RETURNING *
                """, (row, n) -> map(row), product.id(), product.campaignId(), product.businessId(),
                product.name(), product.imageUrl(), product.priceVnd(), product.commissionRate(), product.active(), product.discountRate());
    }

    @Override
    public Optional<Product> findByCampaign(UUID campaignId) {
        return jdbc.query("SELECT * FROM campaign_shop_products WHERE campaign_id=?",
                (row, n) -> map(row), campaignId).stream().findFirst();
    }

    @Override
    public Optional<Product> findByCampaignForUpdate(UUID campaignId) {
        return jdbc.query("SELECT * FROM campaign_shop_products WHERE campaign_id=? FOR UPDATE",
                (row, n) -> map(row), campaignId).stream().findFirst();
    }

    private Product map(java.sql.ResultSet row) throws java.sql.SQLException {
        return new Product(row.getObject("id", UUID.class), row.getObject("campaign_id", UUID.class),
                row.getObject("business_id", UUID.class), row.getString("name"), row.getString("image_url"),
                row.getLong("price_vnd"), row.getBigDecimal("commission_rate"), row.getBoolean("active"),
                row.getBigDecimal("discount_rate"));
    }
}
