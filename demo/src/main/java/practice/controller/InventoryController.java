package practice.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Min;
import practice.Dto.InventoryAvailabilityResponse;
import practice.Dto.InventoryItemCreateRequest;
import practice.Dto.InventoryItemResponse;
import practice.Dto.InventoryItemUpdateRequest;
import practice.Dto.InventoryTransactionResponse;
import practice.Dto.StockMovementRequest;
import practice.security.CustomUserDetails;
import practice.services.InventoryService;

@RestController
@Validated
@RequestMapping("/api/v1/inventory-items")
public class InventoryController {
    private final InventoryService service;

    public InventoryController(InventoryService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryItemResponse create(@AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody InventoryItemCreateRequest request) {
        return service.create(principal, request);
    }

    @GetMapping
    public Page<InventoryItemResponse> list(@AuthenticationPrincipal CustomUserDetails principal,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return service.list(principal, false, pageable);
    }

    @GetMapping("/available")
    public Page<InventoryItemResponse> available(@AuthenticationPrincipal CustomUserDetails principal,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return service.list(principal, true, pageable);
    }

    @GetMapping("/{itemId}")
    public InventoryItemResponse get(@AuthenticationPrincipal CustomUserDetails principal,
                                     @PathVariable Long itemId) {
        return service.get(principal, itemId);
    }

    @PutMapping("/{itemId}")
    public InventoryItemResponse update(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long itemId, @Valid @RequestBody InventoryItemUpdateRequest request) {
        return service.update(principal, itemId, request);
    }

    @GetMapping("/{itemId}/availability")
    public InventoryAvailabilityResponse checkAvailability(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long itemId, @RequestParam @Min(1) int quantity) {
        return service.checkAvailability(principal, itemId, quantity);
    }

    @PostMapping("/{itemId}/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryTransactionResponse moveStock(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long itemId, @Valid @RequestBody StockMovementRequest request) {
        return service.moveStock(principal, itemId, request);
    }

    @GetMapping("/{itemId}/transactions")
    public Page<InventoryTransactionResponse> history(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long itemId,
            @PageableDefault(size = 20, sort = "occurredAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.history(principal, itemId, pageable);
    }
}
