package practice.Dto;

import java.util.List;

public record SensorIngestionResponse(SensorReadingResponse reading, boolean abnormal,
                                      List<String> abnormalParameters, IncidentSummary incident) { }
