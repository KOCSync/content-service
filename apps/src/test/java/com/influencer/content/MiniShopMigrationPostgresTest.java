package com.influencer.content;

import liquibase.Contexts;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "YOUTUBE_TEST_POSTGRES_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres")
class MiniShopMigrationPostgresTest {
    @Test
    void migrationEnforcesCampaignLinkAndOrderConstraints() throws Exception {
        String url = System.getenv("YOUTUBE_TEST_POSTGRES_URL");
        var admin = new JdbcTemplate(new DriverManagerDataSource(url, "kyc_e2e", ""));
        String schema = "mini_shop_test_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("CREATE SCHEMA " + schema);
        try {
            var data = new DriverManagerDataSource(url + "?currentSchema=" + schema, "kyc_e2e", "");
            var jdbc = new JdbcTemplate(data);
            try (var liquibase = new Liquibase("db/changelog/changes/039-campaign-mini-shop.xml",
                    new ClassLoaderResourceAccessor(), new JdbcConnection(data.getConnection()))) {
                liquibase.update(new Contexts());
                UUID product = UUID.randomUUID(), campaign = UUID.randomUUID(), business = UUID.randomUUID();
                UUID link = UUID.randomUUID(), koc = UUID.randomUUID();
                jdbc.update("INSERT INTO campaign_shop_products(id,campaign_id,business_id,name,price_vnd,commission_rate) VALUES (?,?,?,?,?,?)",
                        product, campaign, business, "Sample", 100000, 10);
                jdbc.update("INSERT INTO campaign_shop_links(id,campaign_id,product_id,koc_id,token_hash) VALUES (?,?,?,?,?)",
                        link, campaign, product, koc, "a".repeat(64));
                String insert = "INSERT INTO campaign_shop_orders(id,order_code,campaign_id,product_id,business_id,koc_id,link_id,product_name,quantity,unit_price_vnd,commission_rate,customer_name,customer_phone,delivery_address) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
                jdbc.update(insert, UUID.randomUUID(), "ORD1", campaign, product, business, koc, link,
                        "Sample", 2, 100000, 10, "Customer", "0123456789", "Address");
                assertThat(jdbc.queryForObject("SELECT count(*) FROM campaign_shop_orders", Integer.class)).isEqualTo(1);
                assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "ORD2", campaign, product,
                        business, UUID.randomUUID(), link, "Sample", 2, 100000, 10, "Customer", "0123456789", "Address"))
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
                assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "ORD3", campaign, product,
                        business, koc, link, "Sample", 0, 100000, 10, "Customer", "0123456789", "Address"))
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
                assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "ORD4", campaign, product,
                        UUID.randomUUID(), koc, link, "Sample", 1, 100000, 10, "Customer", "0123456789", "Address"))
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            }
        } finally {
            admin.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }
}
