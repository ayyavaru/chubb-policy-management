package com.chubb.policy;

import com.chubb.policy.application.PolicyNotFoundException;
import com.chubb.policy.application.PolicyService;
import com.chubb.policy.domain.LineOfBusiness;
import com.chubb.policy.domain.Policy;
import com.chubb.policy.domain.PolicyStatus;
import com.chubb.policy.infrastructure.PolicyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PolicyServiceTest {

    @Mock
    PolicyRepository repository;

    @InjectMocks
    PolicyService service;

    private static Policy policy() {
        return new Policy("POL-2026-000001", "Pacific Logistics", LineOfBusiness.MARINE, PolicyStatus.ACTIVE,
                new BigDecimal("1200"), "SGD", LocalDate.now(), LocalDate.now().plusDays(365), "Singapore", "A. Tan");
    }

    @Test
    void flagMarksEveryRequestedPolicy() {
        Policy p = policy();
        when(repository.findAllById(anySet())).thenReturn(List.of(p));
        assertEquals(1, service.flag(List.of(UUID.randomUUID())));
        assertTrue(p.isFlaggedForReview());
    }

    @Test
    void flagRejectsEmptyIds() {
        assertThrows(IllegalArgumentException.class, () -> service.flag(List.of()));
    }

    @Test
    void flagFailsWhenAnyIdIsUnknown() {
        when(repository.findAllById(anySet())).thenReturn(List.of());
        assertThrows(PolicyNotFoundException.class, () -> service.flag(List.of(UUID.randomUUID())));
    }
}
