package practice.Dto;

import java.util.List;

public record IncidentDetailResponse(IncidentResponse incident,
                                     List<IncidentStatusHistoryResponse> statusHistory) { }
