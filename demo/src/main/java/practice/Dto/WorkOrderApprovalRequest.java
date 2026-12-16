package practice.Dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record WorkOrderApprovalRequest(@NotNull Boolean approved,
                                       @Size(max = 500) String rejectionReason) { }
