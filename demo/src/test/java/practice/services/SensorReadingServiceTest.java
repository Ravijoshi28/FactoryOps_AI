package practice.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.SensorReadingRequest;
import practice.Repository.IncidentRepository;
import practice.Repository.MachineRepository;
import practice.Repository.SensorReadingRepository;
import practice.entity.Incident;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;
import practice.entity.Machine;
import practice.entity.MachineOperatingLimit;
import practice.entity.MachineStatus;
import practice.entity.Organization;
import practice.entity.OrganizationRole;
import practice.entity.SensorReading;
import practice.entity.User;
import practice.integration.IncidentCreatedEvent;
import practice.integration.IncidentEventPublisher;
import practice.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class SensorReadingServiceTest {
    @Mock private MachineRepository machines;
    @Mock private SensorReadingRepository readings;
    @Mock private IncidentRepository incidents;
    @Mock private IncidentEventPublisher incidentEvents;
    @InjectMocks private SensorReadingService service;

    private CustomUserDetails principal;
    private Machine machine;

    @BeforeEach
    void setUp() {
        Organization organization = new Organization();
        organization.setId(7L);
        User user = new User();
        user.setId(9L);
        user.setEmail("operator@example.test");
        user.setPassword("irrelevant");
        user.setRole(OrganizationRole.OPERATOR);
        user.setOrganization(organization);
        principal = new CustomUserDetails(user);

        machine = new Machine();
        machine.setId(20L);
        machine.setName("Press 1");
        machine.setMachineCode("PRESS-1");
        machine.setStatus(MachineStatus.OPERATIONAL);
        machine.setOrganization(organization);
        machine.setOperatingLimits(new ArrayList<>());
        MachineOperatingLimit temperature = new MachineOperatingLimit();
        temperature.setMachine(machine);
        temperature.setParameterKey("TEMPERATURE");
        temperature.setMaximumValue(new BigDecimal("100"));
        machine.getOperatingLimits().add(temperature);

    }

    private void stubMachineAndReadingSave() {
        when(machines.findByIdAndOrganizationIdForUpdate(20L, 7L)).thenReturn(Optional.of(machine));
        when(readings.save(any(SensorReading.class))).thenAnswer(call -> {
            SensorReading reading = call.getArgument(0);
            reading.setId(50L);
            return reading;
        });
    }

    @Test
    void persistsNormalReadingWithoutCreatingIncident() {
        stubMachineAndReadingSave();
        var response = service.ingest(principal, 20L, request("80", Instant.now()));

        assertFalse(response.abnormal());
        assertEquals(50L, response.reading().id());
        assertTrue(response.abnormalParameters().isEmpty());
        verifyNoInteractions(incidents, incidentEvents);
    }

    @Test
    void createsCriticalIncidentAndPublishesVersionedEventForAbnormalReading() {
        stubMachineAndReadingSave();
        when(incidents.findFirstByMachineIdAndStatusInOrderByDetectedAtDesc(eq(20L), anyCollection()))
                .thenReturn(Optional.empty());
        when(incidents.save(any(Incident.class))).thenAnswer(call -> {
            Incident incident = call.getArgument(0);
            incident.setId(60L);
            return incident;
        });

        var response = service.ingest(principal, 20L, request("130", Instant.now()));

        assertTrue(response.abnormal());
        assertEquals(IncidentSeverity.CRITICAL, response.incident().severity());
        assertEquals(IncidentStatus.OPEN, response.incident().status());
        assertEquals(MachineStatus.CRITICAL, machine.getStatus());
        ArgumentCaptor<IncidentCreatedEvent> event = ArgumentCaptor.forClass(IncidentCreatedEvent.class);
        verify(incidentEvents).publish(event.capture());
        assertEquals(1, event.getValue().schemaVersion());
        assertEquals(60L, event.getValue().incidentId());
        assertEquals(20L, event.getValue().machineId());
        assertEquals(new BigDecimal("130"), event.getValue().temperature());
    }

    @Test
    void reusesActiveIncidentAndDoesNotLowerItsSeverity() {
        stubMachineAndReadingSave();
        Incident active = new Incident();
        active.setId(60L);
        active.setTitle("Existing incident");
        active.setSeverity(IncidentSeverity.CRITICAL);
        active.setStatus(IncidentStatus.INVESTIGATING);
        active.setDetectedAt(Instant.now());
        when(incidents.findFirstByMachineIdAndStatusInOrderByDetectedAtDesc(eq(20L), anyCollection()))
                .thenReturn(Optional.of(active));

        var response = service.ingest(principal, 20L, request("105", Instant.now()));

        assertTrue(response.abnormal());
        assertEquals(IncidentSeverity.CRITICAL, response.incident().severity());
        assertEquals(IncidentStatus.INVESTIGATING, response.incident().status());
        verify(incidents, never()).save(any(Incident.class));
        verifyNoInteractions(incidentEvents);
    }

    @Test
    void doesNotRevealMachineFromAnotherOrganization() {
        when(machines.findByIdAndOrganizationIdForUpdate(20L, 7L)).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class,
                () -> service.ingest(principal, 20L, request("80", Instant.now())));
        verifyNoInteractions(readings, incidents, incidentEvents);
    }

    private SensorReadingRequest request(String temperature, Instant recordedAt) {
        return new SensorReadingRequest(new BigDecimal(temperature), new BigDecimal("1.0"),
                new BigDecimal("10.0"), null, recordedAt);
    }
}
