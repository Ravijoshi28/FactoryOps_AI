package practice.Dto;

import java.time.Instant;

import java.util.Map;

public record DiagnosisRecordResponse(Long id, int version, String status, Instant createdAt,
                                      Map<String, Object> diagnosis) { }
