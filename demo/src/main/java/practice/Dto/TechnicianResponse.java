package practice.Dto;

import java.util.List;
import practice.entity.TechnicianAvailability;

public record TechnicianResponse(Long id, Long userId, String name, String email,
                                 List<String> skills, TechnicianAvailability availability) { }
