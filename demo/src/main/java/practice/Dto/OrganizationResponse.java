package practice.Dto;

import java.time.LocalDateTime;

public record OrganizationResponse(Long id, String name, String industry, String address,
                                   LocalDateTime createdAt, LocalDateTime updatedAt) { }
