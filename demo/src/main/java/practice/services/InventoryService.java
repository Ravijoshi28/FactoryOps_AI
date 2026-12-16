package practice.services;

import java.time.Instant;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.InventoryAvailabilityResponse;
import practice.Dto.InventoryItemCreateRequest;
import practice.Dto.InventoryItemResponse;
import practice.Dto.InventoryItemUpdateRequest;
import practice.Dto.InventoryTransactionResponse;
import practice.Dto.StockMovementRequest;
import practice.Repository.InventoryItemRepository;
import practice.Repository.InventoryTransactionRepository;
import practice.Repository.OrganizationRepository;
import practice.entity.InventoryItem;
import practice.entity.InventoryTransaction;
import practice.entity.OrganizationRole;
import practice.entity.StockMovementType;
import practice.security.CustomUserDetails;

@Service
public class InventoryService {
    private static final int MAX_PAGE_SIZE = 100;

    private final InventoryItemRepository items;
    private final InventoryTransactionRepository transactions;
    private final OrganizationRepository organizations;

    public InventoryService(InventoryItemRepository items, InventoryTransactionRepository transactions,
                            OrganizationRepository organizations) {
        this.items = items;
        this.transactions = transactions;
        this.organizations = organizations;
    }

    @Transactional
    public InventoryItemResponse create(CustomUserDetails principal, InventoryItemCreateRequest request) {
        requireInventoryManager(principal);
        String partNumber = normalizePartNumber(request.partNumber());
        if (items.existsByOrganizationIdAndPartNumber(principal.getOrganizationId(), partNumber)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An item with this part number already exists in your organization");
        }
        InventoryItem item = new InventoryItem();
        item.setName(request.name().trim());
        item.setPartNumber(partNumber);
        item.setDescription(trimToNull(request.description()));
        item.setAvailableQuantity(request.initialQuantity());
        item.setMinimumStockLevel(request.minimumStockLevel());
        item.setOrganization(organizations.getReferenceById(principal.getOrganizationId()));
        item = items.save(item);
        if (item.getAvailableQuantity() > 0) {
            saveTransaction(item, StockMovementType.RECEIPT, item.getAvailableQuantity(), "Opening stock", principal.getId());
        }
        return toResponse(item);
    }

    @Transactional
    public InventoryItemResponse update(CustomUserDetails principal, Long itemId, InventoryItemUpdateRequest request) {
        requireInventoryManager(principal);
        InventoryItem item = findItemForUpdate(principal, itemId);
        String partNumber = normalizePartNumber(request.partNumber());
        if (!partNumber.equals(item.getPartNumber())
                && items.existsByOrganizationIdAndPartNumber(principal.getOrganizationId(), partNumber)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An item with this part number already exists in your organization");
        }
        item.setName(request.name().trim());
        item.setPartNumber(partNumber);
        item.setDescription(trimToNull(request.description()));
        item.setMinimumStockLevel(request.minimumStockLevel());
        items.flush();
        return toResponse(item);
    }

    @Transactional(readOnly = true)
    public Page<InventoryItemResponse> list(CustomUserDetails principal, boolean availableOnly, Pageable pageable) {
        validatePageSize(pageable);
        Page<InventoryItem> page = availableOnly
                ? items.findAllByOrganizationIdAndAvailableQuantityGreaterThan(principal.getOrganizationId(), 0, pageable)
                : items.findAllByOrganizationId(principal.getOrganizationId(), pageable);
        return page.map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public InventoryItemResponse get(CustomUserDetails principal, Long itemId) {
        return toResponse(findItem(principal, itemId));
    }

    @Transactional(readOnly = true)
    public InventoryAvailabilityResponse checkAvailability(CustomUserDetails principal, Long itemId, int quantity) {
        if (quantity < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Requested quantity must be positive");
        InventoryItem item = findItem(principal, itemId);
        return new InventoryAvailabilityResponse(item.getId(), quantity, item.getAvailableQuantity(),
                item.getAvailableQuantity() >= quantity);
    }

    @Transactional
    public InventoryTransactionResponse moveStock(CustomUserDetails principal, Long itemId, StockMovementRequest request) {
        requireInventoryManager(principal);
        InventoryItem item = findItemForUpdate(principal, itemId);
        int quantity = request.quantity();
        if (request.type() == StockMovementType.ISSUE && quantity > item.getAvailableQuantity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock for this issue");
        }
        if (request.type() == StockMovementType.RECEIPT && quantity > Integer.MAX_VALUE - item.getAvailableQuantity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock quantity exceeds the supported range");
        }
        int delta = request.type() == StockMovementType.RECEIPT ? quantity : -quantity;
        item.setAvailableQuantity(item.getAvailableQuantity() + delta);
        items.flush();
        InventoryTransaction transaction = saveTransaction(item, request.type(), delta, request.reason().trim(), principal.getId());
        return toResponse(transaction);
    }

    @Transactional(readOnly = true)
    public Page<InventoryTransactionResponse> history(CustomUserDetails principal, Long itemId, Pageable pageable) {
        validatePageSize(pageable);
        findItem(principal, itemId);
        return transactions.findAllByInventoryItemIdOrderByOccurredAtDesc(itemId, pageable).map(this::toResponse);
    }

    private InventoryItem findItem(CustomUserDetails principal, Long itemId) {
        return items.findByIdAndOrganizationId(itemId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory item not found"));
    }

    private InventoryItem findItemForUpdate(CustomUserDetails principal, Long itemId) {
        return items.findByIdAndOrganizationIdForUpdate(itemId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory item not found"));
    }

    private InventoryTransaction saveTransaction(InventoryItem item, StockMovementType type, int delta,
                                                  String reason, Long actorUserId) {
        InventoryTransaction transaction = new InventoryTransaction();
        transaction.setInventoryItem(item);
        transaction.setType(type);
        transaction.setQuantityDelta(delta);
        transaction.setBalanceAfter(item.getAvailableQuantity());
        transaction.setReason(reason);
        transaction.setActorUserId(actorUserId);
        transaction.setOccurredAt(Instant.now());
        return transactions.save(transaction);
    }

    private void requireInventoryManager(CustomUserDetails principal) {
        String role = principal.getRole();
        if (!role.equals(OrganizationRole.OWNER.name()) && !role.equals(OrganizationRole.ADMIN.name())
                && !role.equals(OrganizationRole.MANAGER.name())) {
            throw new AccessDeniedException("Only organization owners, admins, and managers can change inventory");
        }
    }

    private void validatePageSize(Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        }
    }

    private String normalizePartNumber(String value) { return value.trim().toUpperCase(Locale.ROOT); }
    private String trimToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    private InventoryItemResponse toResponse(InventoryItem item) {
        return new InventoryItemResponse(item.getId(), item.getName(), item.getPartNumber(), item.getDescription(),
                item.getAvailableQuantity(), item.getMinimumStockLevel(),
                item.getAvailableQuantity() <= item.getMinimumStockLevel(), item.getCreatedAt(), item.getUpdatedAt());
    }

    private InventoryTransactionResponse toResponse(InventoryTransaction transaction) {
        return new InventoryTransactionResponse(transaction.getId(), transaction.getInventoryItem().getId(),
                transaction.getType(), transaction.getQuantityDelta(), transaction.getBalanceAfter(),
                transaction.getReason(), transaction.getActorUserId(), transaction.getOccurredAt());
    }
}
