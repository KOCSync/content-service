package com.influencer.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.EngagementRuleAuditStore.*;
import com.influencer.content.core.domain.service.EngagementRuleConfig;
import com.influencer.content.core.domain.service.EngagementSignalRules;
import com.influencer.content.infra.persistence.adapter.EngagementRuleAuditJdbcAdapter;
import liquibase.Contexts;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "ENGAGEMENT_TEST_POSTGRES_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres")
class EngagementRulesPostgresTest {
    private static final String ROOT = "db/changelog/changes/";

    @Test
    void migrationPreservesLegacyAuditAndSupportsImmutableReviewAndVersionedReuse() throws Exception {
        String url = System.getenv("ENGAGEMENT_TEST_POSTGRES_URL");
        String schema = "engagement_test_" + UUID.randomUUID().toString().replace("-", "");
        var admin = new JdbcTemplate(new DriverManagerDataSource(url, "audit_e2e", ""));
        admin.execute("CREATE SCHEMA " + schema);
        try {
            var data = new DriverManagerDataSource(url + "?currentSchema=" + schema, "audit_e2e", "");
            var jdbc = new JdbcTemplate(data);
            jdbc.execute("CREATE TABLE published_posts(id uuid PRIMARY KEY)");
            UUID post = UUID.randomUUID();
            jdbc.update("INSERT INTO published_posts VALUES (?)", post);
            try (var legacy = migration(data, "035-post-engagement-audits.xml")) {
                legacy.update(new Contexts());
            }
            jdbc.update("INSERT INTO post_engagement_audits (id, post_id, run_no, status, score) VALUES (?, ?, 1, 'DONE', 22)",
                    UUID.randomUUID(), post);
            try (var change = migration(data, "042-engagement-rule-audits.xml")) {
                change.update(new Contexts());
                var adapter = new EngagementRuleAuditJdbcAdapter(jdbc, new ObjectMapper());
                var tx = new TransactionTemplate(new DataSourceTransactionManager(data));
                Instant now = Instant.parse("2026-12-10T00:00:00Z");
                var config = EngagementRuleConfig.CURRENT;
                var previous = new EngagementRuleConfig("previous", config.provisional(), config.minimumBaseline(),
                        config.likeLow(), config.likeHigh(), config.commentLow(), config.commentHigh(),
                        config.shareLow(), config.shareHigh(), config.viewFraction(), config.interactionFraction(),
                        config.spikeFactor(), config.flatFraction(), config.weights());
                var results = new EngagementSignalRules().evaluate(List.of(), List.of());
                var old = new Audit(UUID.randomUUID(), post, now.minusSeconds(1),
                        new Evidence(previous, results, List.of(), List.of()), null, "NOT_REQUESTED", null);
                tx.execute(status -> adapter.saveOrReuse(old, now.minusSeconds(3600)));
                var candidate = new Audit(UUID.randomUUID(), post, now,
                        new Evidence(config, results, List.of(UUID.randomUUID()), List.of()), null, "PENDING", null);
                assertThat(tx.execute(status -> adapter.saveOrReuse(candidate, now.minusSeconds(3600))).id())
                        .isEqualTo(candidate.id());
                var duplicate = new Audit(UUID.randomUUID(), post, now.plusSeconds(1), candidate.evidence(), null, "PENDING", null);
                assertThat(tx.execute(status -> adapter.saveOrReuse(duplicate, now.minusSeconds(3599))).id())
                        .isEqualTo(candidate.id());
                var review = new Review(UUID.randomUUID(), "Campaign had paid promotion", now.plusSeconds(2));
                adapter.review(post, candidate.id(), review);
                adapter.review(post, candidate.id(), new Review(UUID.randomUUID(), "Different reason", now.plusSeconds(3)));
                adapter.completeSummary(candidate.id(), "Summary", "READY");
                assertThat(adapter.latest(post)).hasValueSatisfying(saved -> {
                    assertThat(saved.review()).isEqualTo(review);
                    assertThat(saved.computedAt()).isEqualTo(now);
                    assertThat(saved.evidence()).isEqualTo(candidate.evidence());
                    assertThat(saved.summary()).isEqualTo("Summary");
                });
                assertThat(adapter.review(UUID.randomUUID(), candidate.id(), review)).isEmpty();

                change.rollback(1, "");
                assertThat(jdbc.queryForObject("SELECT score FROM post_engagement_audits WHERE post_id = ?", Integer.class, post))
                        .isEqualTo(22);
                assertThat(jdbc.queryForObject("SELECT to_regclass('engagement_rule_audits')::text", String.class)).isNull();
                change.update(new Contexts());
                assertThat(jdbc.queryForObject("SELECT count(*) FROM engagement_rule_audits", Long.class)).isZero();
            }
        } finally {
            admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    private Liquibase migration(DataSource data, String file) throws Exception {
        return new Liquibase(ROOT + file, new ClassLoaderResourceAccessor(), new JdbcConnection(data.getConnection()));
    }
}
