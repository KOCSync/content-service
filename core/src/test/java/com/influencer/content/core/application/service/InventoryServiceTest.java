package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageInventoryUseCase;
import com.influencer.content.core.application.port.out.InventoryRepositoryPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ProductInventory;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SEC-1 — ngan truy cap cheo doanh nghiep cho inventories:
 * - list loc theo businessId (null = ADMIN xem tat ca).
 * - update/delete cross-business tra 403.
 * - create gan businessId cua caller vao ban ghi.
 */
class InventoryServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BUSINESS_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    private final FakeInventoryRepo inventories = new FakeInventoryRepo();
    private final FakeAuditLog auditLog = new FakeAuditLog();

    private ManageInventoryUseCase service() {
        return new InventoryService(inventories, auditLog);
    }

    private ManageInventoryUseCase guarded(String campaignStatus) {
        return new InventoryService(inventories, auditLog, new CampaignOpenGuard(id -> campaignStatus));
    }

    @Test
    void createVaUpdate_campaignDaDung_422_khongDoiTonKho() {
        ProductInventory inventory = givenInventory(BUSINESS_ID);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> guarded("CANCELLED").create(BUSINESS_ID,
                        new ManageInventoryUseCase.CreateCommand(CAMPAIGN_ID, "Kem duong", 5)))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> guarded("COMPLETED").update(BUSINESS_ID,
                        inventory.getId(), new ManageInventoryUseCase.UpdateCommand(20)))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThat(inventories.findById(inventory.getId()).orElseThrow().getTotalQuantity()).isEqualTo(10);
        assertThat(inventories.findByCampaignIdAndProductName(CAMPAIGN_ID, "Kem duong")).isEmpty();
    }

    @Test
    void delete_campaignDaDung_vanChoXoa() {
        ProductInventory inventory = givenInventory(BUSINESS_ID);

        guarded("CANCELLED").delete(BUSINESS_ID, inventory.getId());

        assertThat(inventories.findById(inventory.getId())).isEmpty();
    }

    @Test
    void create_campaignDangChay_choQua() {
        assertThat(guarded("ACTIVE").create(BUSINESS_ID,
                new ManageInventoryUseCase.CreateCommand(CAMPAIGN_ID, "Kem duong", 5)).getTotalQuantity()).isEqualTo(5);
    }

    private ProductInventory givenInventory(UUID businessId) {
        ProductInventory inventory = ProductInventory.create(CAMPAIGN_ID, businessId,
                "Son moi", 10, NOW);
        inventories.save(inventory);
        return inventory;
    }

    @Test
    void list_businessChu_thayTonKho() {
        givenInventory(BUSINESS_ID);

        assertThat(service().list(BUSINESS_ID, null)).hasSize(1);
    }

    @Test
    void list_businessKhac_khongThayTonKho() {
        givenInventory(BUSINESS_ID);

        assertThat(service().list(UUID.randomUUID(), null)).isEmpty();
    }

    @Test
    void list_admin_khongLocThayTatCa() {
        givenInventory(BUSINESS_ID);

        assertThat(service().list(null, null)).hasSize(1);
    }

    @Test
    void create_ganTenantCuaCallerVaoBanGhi() {
        ProductInventory created = service().create(BUSINESS_ID,
                new ManageInventoryUseCase.CreateCommand(CAMPAIGN_ID, "Kem duong", 5));

        assertThat(created.getBusinessId()).isEqualTo(BUSINESS_ID);
    }

    @Test
    void update_businessChu_pass() {
        ProductInventory inventory = givenInventory(BUSINESS_ID);

        ProductInventory updated = service().update(BUSINESS_ID, inventory.getId(),
                new ManageInventoryUseCase.UpdateCommand(25));

        assertThat(updated.getTotalQuantity()).isEqualTo(25);
    }

    @Test
    void update_businessKhac_tra403() {
        ProductInventory inventory = givenInventory(BUSINESS_ID);

        assertThatThrownBy(() -> service().update(UUID.randomUUID(), inventory.getId(),
                new ManageInventoryUseCase.UpdateCommand(25)))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThat(inventories.rows.get(inventory.getId()).getTotalQuantity()).isEqualTo(10);
    }

    @Test
    void update_admin_khongLocTenant_pass() {
        ProductInventory inventory = givenInventory(BUSINESS_ID);

        ProductInventory updated = service().update(null, inventory.getId(),
                new ManageInventoryUseCase.UpdateCommand(30));

        assertThat(updated.getTotalQuantity()).isEqualTo(30);
    }

    @Test
    void delete_businessChu_pass() {
        ProductInventory inventory = givenInventory(BUSINESS_ID);

        service().delete(BUSINESS_ID, inventory.getId());

        assertThat(inventories.rows).isEmpty();
    }

    @Test
    void delete_businessKhac_tra403() {
        ProductInventory inventory = givenInventory(BUSINESS_ID);

        assertThatThrownBy(() -> service().delete(UUID.randomUUID(), inventory.getId()))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThat(inventories.rows).containsKey(inventory.getId());
    }

    @Test
    void create_trungSanPhamTrongCungChienDich_tra409() {
        givenInventory(BUSINESS_ID);

        assertThatThrownBy(() -> service().create(BUSINESS_ID,
                new ManageInventoryUseCase.CreateCommand(CAMPAIGN_ID, "Son moi", 5)))
                .isInstanceOf(ConflictException.class);
    }

    // ===== fakes =====

    private static final class FakeInventoryRepo implements InventoryRepositoryPort {
        final Map<UUID, ProductInventory> rows = new HashMap<>();

        @Override public ProductInventory save(ProductInventory inventory) { rows.put(inventory.getId(), inventory); return inventory; }
        @Override public Optional<ProductInventory> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        @Override public Optional<ProductInventory> findByCampaignIdAndProductName(UUID campaignId, String productName) {
            return rows.values().stream().filter(i -> campaignId.equals(i.getCampaignId())
                    && productName.equals(i.getProductName())).findFirst();
        }
        @Override public List<ProductInventory> findByCampaignId(UUID campaignId) {
            return rows.values().stream().filter(i -> campaignId.equals(i.getCampaignId())).toList();
        }
        @Override public List<ProductInventory> findByBusinessId(UUID businessId) {
            return rows.values().stream().filter(i -> businessId.equals(i.getBusinessId())).toList();
        }
        @Override public List<ProductInventory> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return rows.values().stream().filter(i -> businessId.equals(i.getBusinessId())
                    && campaignId.equals(i.getCampaignId())).toList();
        }
        @Override public List<ProductInventory> findAll() { return new ArrayList<>(rows.values()); }
        @Override public void deleteById(UUID id) { rows.remove(id); }
    }

    private static final class FakeAuditLog implements com.influencer.content.core.application.port.out.ContentAuditLogPort {
        final java.util.ArrayList<com.influencer.content.core.domain.model.ContentAuditLog> logs = new java.util.ArrayList<>();
        @Override public void append(com.influencer.content.core.domain.model.ContentAuditLog log) { logs.add(log); }
    }
}
