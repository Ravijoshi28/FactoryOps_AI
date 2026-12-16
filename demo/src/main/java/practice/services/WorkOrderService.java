package practice.services;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.WorkOrderApprovalRequest;
import practice.Dto.WorkOrderAssignmentRequest;
import practice.Dto.WorkOrderCreateRequest;
import practice.Dto.WorkOrderPartRequest;
import practice.Dto.WorkOrderPartResponse;
import practice.Dto.WorkOrderResponse;
import practice.Dto.WorkOrderStatusUpdateRequest;
import practice.Repository.IncidentRepository;
import practice.Repository.InventoryItemRepository;
import practice.Repository.InventoryTransactionRepository;
import practice.Repository.MachineRepository;
import practice.Repository.TechnicianRepository;
import practice.Repository.WorkOrderRepository;
import practice.entity.Incident;
import practice.entity.IncidentStatus;
import practice.entity.IncidentStatusHistory;
import practice.entity.InventoryItem;
import practice.entity.InventoryTransaction;
import practice.entity.OrganizationRole;
import practice.entity.StockMovementType;
import practice.entity.Technician;
import practice.entity.TechnicianAvailability;
import practice.entity.WorkOrder;
import practice.entity.WorkOrderPart;
import practice.entity.WorkOrderStatus;
import practice.security.CustomUserDetails;

@Service
public class WorkOrderService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final List<WorkOrderStatus> OPEN_STATUSES = List.of(
            WorkOrderStatus.PENDING, WorkOrderStatus.APPROVED, WorkOrderStatus.ASSIGNED, WorkOrderStatus.IN_PROGRESS);

    private final WorkOrderRepository workOrders;
    private final IncidentRepository incidents;
    private final InventoryItemRepository inventoryItems;
    private final InventoryTransactionRepository inventoryTransactions;
    private final TechnicianRepository technicians;
    private final MachineRepository machines;

    public WorkOrderService(WorkOrderRepository workOrders, IncidentRepository incidents,
                            InventoryItemRepository inventoryItems, InventoryTransactionRepository inventoryTransactions,
                            TechnicianRepository technicians, MachineRepository machines) {
        this.workOrders = workOrders;
        this.incidents = incidents;
        this.inventoryItems = inventoryItems;
        this.inventoryTransactions = inventoryTransactions;
        this.technicians = technicians;
        this.machines = machines;
    }

    @Transactional
    public WorkOrderResponse create(CustomUserDetails principal, WorkOrderCreateRequest request) {
        requireManager(principal);
        Long organizationId = principal.getOrganizationId();
        Incident incident = incidents.findByIdAndOrganizationId(request.incidentId(), organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
        machines.findByIdAndOrganizationIdForUpdate(incident.getMachine().getId(), organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        incident = incidents.findByIdAndOrganizationIdForUpdate(request.incidentId(), organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
        if (incident.getStatus() != IncidentStatus.DIAGNOSED && incident.getStatus() != IncidentStatus.AWAITING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A proposed work order requires a diagnosed incident");
        }
        if (workOrders.existsByIncidentIdAndStatusIn(incident.getId(), OPEN_STATUSES)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An active work order already exists for this incident");
        }
        Map<Long, InventoryItem> requiredItems = lockAndCheckParts(request.requiredParts(), organizationId);

        WorkOrder workOrder = new WorkOrder();
        workOrder.setIncident(incident);
        workOrder.setMachine(incident.getMachine());
        workOrder.setDescription(request.description().trim());
        workOrder.setPriority(request.priority());
        workOrder.setStatus(WorkOrderStatus.PENDING);
        workOrder.setScheduledAt(request.scheduledAt());
        for (WorkOrderPartRequest partRequest : request.requiredParts()) {
            WorkOrderPart part = new WorkOrderPart();
            part.setWorkOrder(workOrder);
            part.setInventoryItem(requiredItems.get(partRequest.inventoryItemId()));
            part.setQuantityRequired(partRequest.quantityRequired());
            workOrder.getRequiredParts().add(part);
        }
        if (incident.getStatus() == IncidentStatus.DIAGNOSED) {
            recordIncidentStatus(incident, IncidentStatus.AWAITING_APPROVAL, principal.getId());
        }
        return toResponse(workOrders.save(workOrder));
    }

    @Transactional(readOnly = true)
    public Page<WorkOrderResponse> list(CustomUserDetails principal, Long incidentId, Long machineId, Pageable pageable) {
        validatePageSize(pageable);
        return workOrders.searchForOrganization(principal.getOrganizationId(), incidentId, machineId, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public WorkOrderResponse get(CustomUserDetails principal, Long workOrderId) {
        return toResponse(findWorkOrder(principal, workOrderId));
    }

    @Transactional
    public WorkOrderResponse approve(CustomUserDetails principal, Long workOrderId, WorkOrderApprovalRequest request) {
        requireManager(principal);
        WorkOrder workOrder = findWorkOrder(principal, workOrderId);
        lockWorkOrderContext(principal, workOrder);
        requireStatus(workOrder, WorkOrderStatus.PENDING);
        if (request.approved()) {
            if (workOrder.getIncident().getStatus() != IncidentStatus.AWAITING_APPROVAL) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The linked incident is not awaiting approval");
            }
            checkRequiredParts(workOrder, principal.getOrganizationId());
            workOrder.setStatus(WorkOrderStatus.APPROVED);
            workOrder.setCancellationReason(null);
        } else {
            workOrder.setStatus(WorkOrderStatus.CANCELLED);
            workOrder.setCancellationReason(trimOrDefault(request.rejectionReason(), "Rejected by approver"));
            if (workOrder.getIncident().getStatus() == IncidentStatus.AWAITING_APPROVAL) {
                recordIncidentStatus(workOrder.getIncident(), IncidentStatus.DIAGNOSED, principal.getId());
            }
        }
        workOrders.flush();
        return toResponse(workOrder);
    }

    @Transactional
    public WorkOrderResponse assign(CustomUserDetails principal, Long workOrderId, WorkOrderAssignmentRequest request) {
        requireManager(principal);
        WorkOrder workOrder = findWorkOrder(principal, workOrderId);
        lockWorkOrderContext(principal, workOrder);
        requireStatus(workOrder, WorkOrderStatus.APPROVED);
        if (workOrder.getAssignedTechnician() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This work order already has an assigned technician");
        }
        checkRequiredParts(workOrder, principal.getOrganizationId());
        Technician technician = technicians.findByIdAndOrganizationIdForUpdate(request.technicianId(), principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        if (technician.getAvailability() != TechnicianAvailability.AVAILABLE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Technician is not available");
        }
        technician.setAvailability(TechnicianAvailability.BUSY);
        workOrder.setAssignedTechnician(technician);
        workOrder.setStatus(WorkOrderStatus.ASSIGNED);
        workOrders.flush();
        return toResponse(workOrder);
    }

    @Transactional
    public WorkOrderResponse updateStatus(CustomUserDetails principal, Long workOrderId,
                                         WorkOrderStatusUpdateRequest request) {
        WorkOrder workOrder = findWorkOrder(principal, workOrderId);
        lockWorkOrderContext(principal, workOrder);
        WorkOrderStatus current = workOrder.getStatus();
        WorkOrderStatus target = request.status();
        if (target == current) return toResponse(workOrder);
        if (target == WorkOrderStatus.APPROVED || target == WorkOrderStatus.ASSIGNED || target == WorkOrderStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Use the approval or assignment action for this status");
        }
        if (target == WorkOrderStatus.CANCELLED) {
            requireManager(principal);
            if (!OPEN_STATUSES.contains(current)) throw invalidTransition(current, target);
        } else if (target == WorkOrderStatus.IN_PROGRESS) {
            requireAssignedTechnicianOrManager(principal, workOrder);
            requireStatus(workOrder, WorkOrderStatus.ASSIGNED);
            if (workOrder.getIncident().getStatus() != IncidentStatus.AWAITING_APPROVAL) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The linked incident is not ready to start work");
            }
            consumeRequiredParts(workOrder, principal.getOrganizationId(), principal.getId());
            recordIncidentStatusIfNeeded(workOrder.getIncident(), IncidentStatus.IN_PROGRESS, principal.getId());
        } else if (target == WorkOrderStatus.COMPLETED) {
            requireAssignedTechnicianOrManager(principal, workOrder);
            requireStatus(workOrder, WorkOrderStatus.IN_PROGRESS);
            if (workOrder.getIncident().getStatus() != IncidentStatus.IN_PROGRESS) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The linked incident is not in progress");
            }
            workOrder.setCompletedAt(Instant.now());
            recordIncidentStatusIfNeeded(workOrder.getIncident(), IncidentStatus.RESOLVED, principal.getId());
        } else {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Unsupported work order status");
        }

        workOrder.setStatus(target);
        if (target == WorkOrderStatus.CANCELLED) {
            workOrder.setCancellationReason(trimOrDefault(request.cancellationReason(), "Cancelled by manager"));
            IncidentStatus incidentStatus = workOrder.getIncident().getStatus();
            if (incidentStatus == IncidentStatus.AWAITING_APPROVAL || incidentStatus == IncidentStatus.IN_PROGRESS) {
                recordIncidentStatus(workOrder.getIncident(), IncidentStatus.DIAGNOSED, principal.getId());
            }
        }
        if (target == WorkOrderStatus.COMPLETED || target == WorkOrderStatus.CANCELLED) {
            releaseAssignedTechnician(workOrder, principal.getOrganizationId());
        }
        workOrders.flush();
        return toResponse(workOrder);
    }

    private Map<Long, InventoryItem> lockAndCheckParts(List<WorkOrderPartRequest> requestedParts, Long organizationId) {
        Set<Long> ids = new HashSet<>();
        for (WorkOrderPartRequest part : requestedParts) {
            if (!ids.add(part.inventoryItemId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each inventory item may appear only once");
            }
        }
        Map<Long, InventoryItem> result = new LinkedHashMap<>();
        ids.stream().sorted().forEach(id -> {
            InventoryItem item = inventoryItems.findByIdAndOrganizationIdForUpdate(id, organizationId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory item not found"));
            result.put(id, item);
        });
        for (WorkOrderPartRequest part : requestedParts) {
            InventoryItem item = result.get(part.inventoryItemId());
            if (item.getAvailableQuantity() < part.quantityRequired()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock for part " + item.getPartNumber());
            }
        }
        return result;
    }

    private void checkRequiredParts(WorkOrder workOrder, Long organizationId) {
        List<WorkOrderPartRequest> requests = workOrder.getRequiredParts().stream()
                .map(part -> new WorkOrderPartRequest(part.getInventoryItem().getId(), part.getQuantityRequired())).toList();
        lockAndCheckParts(requests, organizationId);
    }

    private void consumeRequiredParts(WorkOrder workOrder, Long organizationId, Long actorUserId) {
        List<WorkOrderPart> parts = workOrder.getRequiredParts().stream()
                .sorted(Comparator.comparing(part -> part.getInventoryItem().getId())).toList();
        Map<Long, InventoryItem> lockedItems = new LinkedHashMap<>();
        for (WorkOrderPart part : parts) {
            Long itemId = part.getInventoryItem().getId();
            InventoryItem item = inventoryItems.findByIdAndOrganizationIdForUpdate(itemId, organizationId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory item not found"));
            lockedItems.put(itemId, item);
            if (item.getAvailableQuantity() < part.getQuantityRequired()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock for part " + item.getPartNumber());
            }
        }
        for (WorkOrderPart part : parts) {
            InventoryItem item = lockedItems.get(part.getInventoryItem().getId());
            item.setAvailableQuantity(item.getAvailableQuantity() - part.getQuantityRequired());
        }
        inventoryItems.flush();
        for (WorkOrderPart part : parts) {
            InventoryItem item = lockedItems.get(part.getInventoryItem().getId());
            InventoryTransaction transaction = new InventoryTransaction();
            transaction.setInventoryItem(item);
            transaction.setWorkOrder(workOrder);
            transaction.setType(StockMovementType.ISSUE);
            transaction.setQuantityDelta(-part.getQuantityRequired());
            transaction.setBalanceAfter(item.getAvailableQuantity());
            transaction.setReason("Issued for work order #" + workOrder.getId());
            transaction.setActorUserId(actorUserId);
            transaction.setOccurredAt(Instant.now());
            inventoryTransactions.save(transaction);
        }
    }

    private void releaseAssignedTechnician(WorkOrder workOrder, Long organizationId) {
        Technician assigned = workOrder.getAssignedTechnician();
        if (assigned == null) return;
        Technician technician = technicians.findByIdAndOrganizationIdForUpdate(assigned.getId(), organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        if (technician.getAvailability() == TechnicianAvailability.BUSY) {
            technician.setAvailability(TechnicianAvailability.AVAILABLE);
        }
    }

    private void recordIncidentStatusIfNeeded(Incident incident, IncidentStatus target, Long actorUserId) {
        if (incident.getStatus() != target) recordIncidentStatus(incident, target, actorUserId);
    }

    private void recordIncidentStatus(Incident incident, IncidentStatus target, Long actorUserId) {
        IncidentStatus previous = incident.getStatus();
        incident.setStatus(target);
        if (target == IncidentStatus.RESOLVED) incident.setResolvedAt(Instant.now());
        else if (previous == IncidentStatus.RESOLVED) incident.setResolvedAt(null);
        IncidentStatusHistory history = new IncidentStatusHistory();
        history.setIncident(incident);
        history.setFromStatus(previous);
        history.setToStatus(target);
        history.setActorUserId(actorUserId);
        history.setChangedAt(Instant.now());
        incident.getStatusHistory().add(history);
    }

    private WorkOrder findWorkOrder(CustomUserDetails principal, Long workOrderId) {
        return workOrders.findByIdAndOrganizationId(workOrderId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Work order not found"));
    }

    private void lockWorkOrderContext(CustomUserDetails principal, WorkOrder workOrder) {
        Long organizationId = principal.getOrganizationId();
        machines.findByIdAndOrganizationIdForUpdate(workOrder.getMachine().getId(), organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        incidents.findByIdAndOrganizationIdForUpdate(workOrder.getIncident().getId(), organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
    }

    private void requireAssignedTechnicianOrManager(CustomUserDetails principal, WorkOrder workOrder) {
        if (isManager(principal)) return;
        if (!OrganizationRole.TECHNICIAN.name().equals(principal.getRole()) || workOrder.getAssignedTechnician() == null
                || !workOrder.getAssignedTechnician().getUser().getId().equals(principal.getId())) {
            throw new AccessDeniedException("Only the assigned technician or an organization manager can update this work order");
        }
    }

    private void requireManager(CustomUserDetails principal) {
        if (!isManager(principal)) throw new AccessDeniedException("Only organization owners, admins, and managers can manage work orders");
    }

    private boolean isManager(CustomUserDetails principal) {
        String role = principal.getRole();
        return role.equals(OrganizationRole.OWNER.name()) || role.equals(OrganizationRole.ADMIN.name())
                || role.equals(OrganizationRole.MANAGER.name());
    }

    private void requireStatus(WorkOrder workOrder, WorkOrderStatus required) {
        if (workOrder.getStatus() != required) throw invalidTransition(workOrder.getStatus(), required);
    }

    private ResponseStatusException invalidTransition(WorkOrderStatus current, WorkOrderStatus target) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Work order cannot transition from " + current + " to " + target);
    }

    private String trimOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private void validatePageSize(Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        }
    }

    private WorkOrderResponse toResponse(WorkOrder workOrder) {
        List<WorkOrderPartResponse> partResponses = workOrder.getRequiredParts().stream().map(part -> {
            InventoryItem item = part.getInventoryItem();
            return new WorkOrderPartResponse(item.getId(), item.getName(), item.getPartNumber(),
                    part.getQuantityRequired(), item.getAvailableQuantity(),
                    item.getAvailableQuantity() >= part.getQuantityRequired());
        }).toList();
        Technician assigned = workOrder.getAssignedTechnician();
        return new WorkOrderResponse(workOrder.getId(), workOrder.getIncident().getId(), workOrder.getMachine().getId(),
                workOrder.getMachine().getName(), workOrder.getMachine().getMachineCode(),
                assigned == null ? null : assigned.getId(), assigned == null ? null : assigned.getUser().getName(),
                workOrder.getDescription(), workOrder.getPriority(), workOrder.getStatus(), workOrder.getScheduledAt(),
                workOrder.getCompletedAt(), workOrder.getCancellationReason(), partResponses,
                workOrder.getCreatedAt(), workOrder.getUpdatedAt());
    }
}
