package practice.Dto;

import java.time.Instant;
import practice.entity.IncidentStatus;

public record IncidentStatusHistoryResponse(IncidentStatus fromStatus, IncidentStatus toStatus,
                                            Long actorUserId, Instant changedAt) { }
