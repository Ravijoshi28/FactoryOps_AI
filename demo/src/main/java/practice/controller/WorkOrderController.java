package practice.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import practice.Dto.WorkOrderApprovalRequest;
import practice.Dto.WorkOrderAssignmentRequest;
import practice.Dto.WorkOrderCreateRequest;
import practice.Dto.WorkOrderResponse;
import practice.Dto.WorkOrderStatusUpdateRequest;
import practice.security.CustomUserDetails;
import practice.services.WorkOrderService;

@RestController
@RequestMapping("/api/v1")
public class WorkOrderController {
    private final WorkOrderService service;

    public WorkOrderController(WorkOrderService service) { this.service = service; }

    @PostMapping("/work-orders")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkOrderResponse create(@AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody WorkOrderCreateRequest request) {
        return service.create(principal, request);
    }

    @GetMapping("/work-orders")
    public Page<WorkOrderResponse> list(@AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) Long incidentId,
            @RequestParam(required = false) Long machineId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.list(principal, incidentId, machineId, pageable);
    }

    @GetMapping("/work-orders/{workOrderId}")
    public WorkOrderResponse get(@AuthenticationPrincipal CustomUserDetails principal,
                                 @PathVariable Long workOrderId) {
        return service.get(principal, workOrderId);
    }

    @PatchMapping("/work-orders/{workOrderId}/approval")
    public WorkOrderResponse approve(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long workOrderId, @Valid @RequestBody WorkOrderApprovalRequest request) {
        return service.approve(principal, workOrderId, request);
    }

    @PatchMapping("/work-orders/{workOrderId}/assignment")
    public WorkOrderResponse assign(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long workOrderId, @Valid @RequestBody WorkOrderAssignmentRequest request) {
        return service.assign(principal, workOrderId, request);
    }

    @PatchMapping("/work-orders/{workOrderId}/status")
    public WorkOrderResponse updateStatus(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long workOrderId, @Valid @RequestBody WorkOrderStatusUpdateRequest request) {
        return service.updateStatus(principal, workOrderId, request);
    }

    @GetMapping("/incidents/{incidentId}/work-orders")
    public Page<WorkOrderResponse> byIncident(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long incidentId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.list(principal, incidentId, null, pageable);
    }

    @GetMapping("/machines/{machineId}/work-orders")
    public Page<WorkOrderResponse> byMachine(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long machineId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.list(principal, null, machineId, pageable);
    }
}
