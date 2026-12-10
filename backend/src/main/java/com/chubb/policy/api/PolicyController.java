package com.chubb.policy.api;

import com.chubb.policy.application.PolicyService;
import com.chubb.policy.application.PolicySummary;
import com.chubb.policy.domain.LineOfBusiness;
import com.chubb.policy.domain.Policy;
import com.chubb.policy.domain.PolicyStatus;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/policies")
@Tag(name = "Policies")
public class PolicyController {

    private static final Set<String> SORTABLE = Set.of(
            "policyNumber", "policyholderName", "premiumAmount", "effectiveDate", "expiryDate", "status", "createdAt");

    private final PolicyService service;

    public PolicyController(PolicyService service) {
        this.service = service;
    }

    @GetMapping
    public Page<PolicyResponse> list(@RequestParam(required = false) String search,
                                     @RequestParam(required = false) PolicyStatus status,
                                     @RequestParam(required = false) LineOfBusiness lineOfBusiness,
                                     @RequestParam(required = false) String region,
                                     @RequestParam(required = false) Boolean flaggedForReview,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size,
                                     @RequestParam(defaultValue = "policyNumber") String sortBy,
                                     @RequestParam(defaultValue = "asc") String sortDirection) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size must be between 1 and 100");
        }
        if (!SORTABLE.contains(sortBy)) {
            throw new IllegalArgumentException("Unsupported sortBy field: " + sortBy);
        }
        Sort sort = Sort.by("desc".equalsIgnoreCase(sortDirection) ? Sort.Direction.DESC : Sort.Direction.ASC, sortBy);
        return service.search(search, status, lineOfBusiness, region, flaggedForReview, PageRequest.of(page, size, sort))
                .map(PolicyResponse::from);
    }

    @GetMapping("/{id}")
    public PolicyResponse get(@PathVariable UUID id) {
        return PolicyResponse.from(service.get(id));
    }

    @PatchMapping("/flag")
    public Map<String, Object> flag(@Valid @RequestBody FlagRequest request) {
        int count = service.flag(request.policyIds());
        return Map.of("flaggedCount", count, "message", "Policies flagged for review");
    }

    @GetMapping("/summary")
    public PolicySummary summary() {
        return service.summary();
    }

    public record FlagRequest(@NotEmpty List<UUID> policyIds) {}

    public record PolicyResponse(UUID id, String policyNumber, String policyholderName, LineOfBusiness lineOfBusiness,
                                 PolicyStatus status, BigDecimal premiumAmount, String currency,
                                 LocalDate effectiveDate, LocalDate expiryDate, String region, String underwriter,
                                 boolean flaggedForReview, Instant createdAt, Instant updatedAt) {
        static PolicyResponse from(Policy p) {
            return new PolicyResponse(p.getId(), p.getPolicyNumber(), p.getPolicyholderName(), p.getLineOfBusiness(),
                    p.getStatus(), p.getPremiumAmount(), p.getCurrency(), p.getEffectiveDate(), p.getExpiryDate(),
                    p.getRegion(), p.getUnderwriter(), p.isFlaggedForReview(), p.getCreatedAt(), p.getUpdatedAt());
        }
    }
}
