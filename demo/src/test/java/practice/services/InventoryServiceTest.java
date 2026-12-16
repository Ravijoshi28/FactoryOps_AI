package practice.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.StockMovementRequest;
import practice.Repository.InventoryItemRepository;
import practice.Repository.InventoryTransactionRepository;
import practice.Repository.OrganizationRepository;
import practice.entity.InventoryItem;
import practice.entity.InventoryTransaction;
import practice.entity.Organization;
import practice.entity.OrganizationRole;
import practice.entity.StockMovementType;
import practice.entity.User;
import practice.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {
    @Mock private InventoryItemRepository items;
    @Mock private InventoryTransactionRepository transactions;
    @Mock private OrganizationRepository organizations;
    @InjectMocks private InventoryService service;

    private CustomUserDetails principal;
    private InventoryItem item;

    @BeforeEach
    void setUp() {
        Organization organization = new Organization();
        organization.setId(7L);
        User user = new User();
        user.setId(9L);
        user.setEmail("manager@example.test");
        user.setPassword("irrelevant");
        user.setRole(OrganizationRole.MANAGER);
        user.setOrganization(organization);
        principal = new CustomUserDetails(user);

        item = new InventoryItem();
        item.setId(5L);
        item.setName("Bearing");
        item.setPartNumber("BRG-5");
        item.setAvailableQuantity(2);
        item.setMinimumStockLevel(1);
        item.setOrganization(organization);
        when(items.findByIdAndOrganizationIdForUpdate(5L, 7L)).thenReturn(Optional.of(item));
    }

    @Test
    void rejectsIssueThatWouldMakeStockNegative() {
        StockMovementRequest request = new StockMovementRequest(StockMovementType.ISSUE, 3, "Work order");

        assertThrows(ResponseStatusException.class, () -> service.moveStock(principal, 5L, request));

        assertEquals(2, item.getAvailableQuantity());
        verify(items, never()).flush();
        verify(transactions, never()).save(any(InventoryTransaction.class));
    }

    @Test
    void receiptUpdatesBalanceAndWritesAuditTransaction() {
        when(transactions.save(any(InventoryTransaction.class))).thenAnswer(call -> {
            InventoryTransaction transaction = call.getArgument(0);
            transaction.setId(100L);
            return transaction;
        });

        var result = service.moveStock(principal, 5L,
                new StockMovementRequest(StockMovementType.RECEIPT, 4, "Supplier delivery"));

        assertEquals(6, item.getAvailableQuantity());
        assertEquals(4, result.quantityDelta());
        assertEquals(6, result.balanceAfter());
        assertEquals("Supplier delivery", result.reason());
        verify(items).flush();
        verify(transactions).save(any(InventoryTransaction.class));
    }
}
