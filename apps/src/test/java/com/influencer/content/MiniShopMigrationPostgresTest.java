package com.influencer.content;

import liquibase.Contexts;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.ShopCheckoutPort.Delivery;
import com.influencer.content.core.application.service.ShopCheckoutService;
import com.influencer.content.core.domain.model.CampaignCoupon;
import com.influencer.content.core.domain.model.ShopOrder.Status;
import com.influencer.content.infra.persistence.adapter.BatchTransactionAdapter;
import com.influencer.content.infra.shop.ShopCheckoutJdbcAdapter;
import com.influencer.content.infra.shop.ShopProductJdbcAdapter;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "YOUTUBE_TEST_POSTGRES_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres")
class MiniShopMigrationPostgresTest {
    @Test
    void checkoutAndReconciliationUseCouponOwnerAndDiscountedAmount() throws Exception {
        String url = System.getenv("YOUTUBE_TEST_POSTGRES_URL");
        var admin = new JdbcTemplate(new DriverManagerDataSource(url, "kyc_e2e", ""));
        String schema = "mini_shop_checkout_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("CREATE SCHEMA " + schema);
        try {
            var data = new DriverManagerDataSource(url + "?currentSchema=" + schema, "kyc_e2e", "");
            var jdbc = new JdbcTemplate(data);
            for (String version : new String[]{"039-campaign-mini-shop.xml", "040-shop-checkout.xml"}) {
                try (var liquibase = new Liquibase("db/changelog/changes/" + version,
                        new ClassLoaderResourceAccessor(), new JdbcConnection(data.getConnection()))) {
                    liquibase.update(new Contexts());
                }
            }
            jdbc.execute("""
                    CREATE TABLE campaign_coupons(id uuid PRIMARY KEY,business_id uuid,campaign_id uuid,koc_id uuid,
                        code varchar(80) UNIQUE,created_at timestamptz,updated_at timestamptz,UNIQUE(campaign_id,koc_id))
                    """);
            var owner = UUID.randomUUID();
            var campaign = UUID.randomUUID();
            var creatorA = UUID.randomUUID();
            var creatorB = UUID.randomUUID();
            var workspace = UUID.randomUUID();
            var agreements = mock(CampaignAgreementPort.class);
            when(agreements.existsJoined(campaign, creatorA)).thenReturn(true);
            when(agreements.existsJoined(campaign, creatorB)).thenReturn(true);
            for (UUID creator : new UUID[]{creatorA, creatorB}) {
                when(agreements.findCoupon(campaign, creator)).thenAnswer(invocation -> jdbc.query(
                        "SELECT id,code,created_at FROM campaign_coupons WHERE campaign_id=? AND koc_id=?",
                        (row, index) -> new CampaignCoupon(row.getObject("id", UUID.class), campaign, creator, owner,
                                row.getString("code"), row.getTimestamp("created_at").toInstant(), null),
                        campaign, creator).stream().findFirst());
            }
            var products = new ShopProductJdbcAdapter(jdbc);
            products.save(new com.influencer.content.core.application.port.out.ShopProductRepositoryPort.Product(
                    UUID.randomUUID(), campaign, owner, "Demo", null, 120_000, BigDecimal.TEN, true, BigDecimal.TEN));
            var shop = new ShopCheckoutService(products, new ShopCheckoutJdbcAdapter(jdbc), id -> owner,
                    agreements, user -> user, (id, campaignId, kocId) -> {
                        if (!workspace.equals(id)) throw new com.influencer.content.core.domain.exception.OperationNotPermittedException("Denied");
                    }, new BatchTransactionAdapter(new DataSourceTransactionManager(data)), Clock.systemUTC());
            assertThatThrownBy(() -> shop.promotion(creatorA, campaign, UUID.randomUUID()))
                    .isInstanceOf(com.influencer.content.core.domain.exception.OperationNotPermittedException.class);
            var a = shop.promotion(creatorA, campaign, workspace);
            var b = shop.promotion(creatorB, campaign, workspace);
            assertThat(shop.promotion(creatorA, campaign, workspace)).isEqualTo(a);
            String refA = a.path().split("ref=")[1];
            assertThatThrownBy(() -> shop.quote(campaign, 2, "UNKNOWN", refA))
                    .isInstanceOf(com.influencer.content.core.domain.exception.BadRequestException.class);
            var quote = shop.quote(campaign, 2, b.couponCode().toLowerCase(java.util.Locale.ROOT), refA);
            assertThat(quote.discount()).isEqualByComparingTo("24000");
            assertThat(quote.total()).isEqualByComparingTo("216000");
            UUID orderId = UUID.randomUUID();
            var delivery = new Delivery("Test", "0123456789", "Test address");
            var receipt = shop.place(campaign, orderId, 2, b.couponCode(), refA, quote.total(), delivery);
            assertThat(shop.place(campaign, orderId, 2, b.couponCode(), refA, quote.total(), delivery)).isEqualTo(receipt);
            var viaLink = shop.quote(campaign, 1, null, refA);
            UUID linkOrder = UUID.randomUUID();
            shop.place(campaign, linkOrder, 1, null, refA, viaLink.total(), delivery);
            shop.changeStatus(owner, campaign, linkOrder, Status.CANCELLED);
            assertThat(shop.list(owner, campaign, 0)).hasSize(2)
                    .anyMatch(order -> order.id().equals(orderId) && creatorB.equals(order.kocId()))
                    .anyMatch(order -> order.id().equals(linkOrder) && creatorA.equals(order.kocId()));
            assertThat(shop.sales(creatorB, campaign).completedOrders()).isZero();
            assertThatThrownBy(() -> shop.changeStatus(UUID.randomUUID(), campaign, orderId, Status.CONFIRMED))
                    .isInstanceOf(com.influencer.content.core.domain.exception.OperationNotPermittedException.class);
            shop.changeStatus(owner, campaign, orderId, Status.CONFIRMED);
            shop.changeStatus(owner, campaign, orderId, Status.COMPLETED);
            var sales = shop.sales(creatorB, campaign);
            assertThat(sales.completedOrders()).isEqualTo(1);
            assertThat(sales.units()).isEqualTo(2);
            assertThat(sales.estimatedCommission()).isEqualByComparingTo("21600");
            assertThat(shop.sales(creatorA, campaign).completedOrders()).isZero();
            assertThat(shop.campaignSales(owner, campaign)).isEqualTo(sales);
        } finally {
            admin.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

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
