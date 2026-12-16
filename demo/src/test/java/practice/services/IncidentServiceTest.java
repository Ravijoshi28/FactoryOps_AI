package practice.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.IncidentStatusUpdateRequest;
import practice.Repository.IncidentRepository;
import practice.entity.Incident;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;
import practice.entity.Machine;
import practice.entity.Organization;
import practice.entity.OrganizationRole;
import practice.entity.User;
import practice.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class IncidentServiceTest {
    @Mock private IncidentRepository incidents;
    @InjectMocks private IncidentService service;

    private CustomUserDetails technician;
    private Incident incident;

    @BeforeEach
    void setUp() {
        Organization organization = new Organization();
        organization.setId(7L);
        User user = new User();
        user.setId(9L);
        user.setEmail("tech@example.test");
        user.setPassword("irrelevant");
        user.setRole(OrganizationRole.TECHNICIAN);
        user.setOrganization(organization);
        technician = new CustomUserDetails(user);

        Machine machine = new Machine();
        machine.setId(20L);
        machine.setName("Press 1");
        machine.setMachineCode("PRESS-1");
        machine.setOrganization(organization);

        incident = new Incident();
        incident.setId(30L);
        incident.setMachine(machine);
        incident.setTitle("Abnormal reading");
        incident.setDescription("Temperature too high");
        incident.setSeverity(IncidentSeverity.HIGH);
        incident.setStatus(IncidentStatus.OPEN);
        when(incidents.findByIdAndOrganizationId(30L, 7L)).thenReturn(Optional.of(incident));
    }

    @Test
    void recordsStatusChangeWithActorAndOrganizationScope() {
        var response = service.updateStatus(technician, 30L,
                new IncidentStatusUpdateRequest(IncidentStatus.INVESTIGATING));

        assertEquals(IncidentStatus.INVESTIGATING, response.status());
        assertEquals(1, incident.getStatusHistory().size());
        assertEquals(IncidentStatus.OPEN, incident.getStatusHistory().getFirst().getFromStatus());
        assertEquals(IncidentStatus.INVESTIGATING, incident.getStatusHistory().getFirst().getToStatus());
        assertEquals(9L, incident.getStatusHistory().getFirst().getActorUserId());
        verify(incidents).findByIdAndOrganizationId(30L, 7L);
        verify(incidents).flush();
    }

    @Test
    void rejectsInvalidTransition() {
        assertThrows(ResponseStatusException.class, () -> service.updateStatus(technician, 30L,
                new IncidentStatusUpdateRequest(IncidentStatus.RESOLVED)));
        assertEquals(IncidentStatus.OPEN, incident.getStatus());
    }

    @Test
    void requiresManagerForApprovalTransition() {
        incident.setStatus(IncidentStatus.DIAGNOSED);

        assertThrows(AccessDeniedException.class, () -> service.updateStatus(technician, 30L,
                new IncidentStatusUpdateRequest(IncidentStatus.AWAITING_APPROVAL)));
        assertEquals(IncidentStatus.DIAGNOSED, incident.getStatus());
    }
}
