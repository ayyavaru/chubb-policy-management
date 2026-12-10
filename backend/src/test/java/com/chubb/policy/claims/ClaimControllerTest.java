package com.chubb.policy.claims;

import com.chubb.policy.domain.LineOfBusiness;
import com.chubb.policy.domain.Policy;
import com.chubb.policy.domain.PolicyStatus;
import com.chubb.policy.infrastructure.PolicyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ClaimControllerTest {

    @Autowired MockMvc mvc;
    @Autowired PolicyRepository policies;

    @Test
    void requiresIdentityHeaders() throws Exception {
        mvc.perform(get("/api/v1/claims"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IDENTITY_REQUIRED"));
    }

    @Test
    void eligibilityReportsMalformedPolicyNumber() throws Exception {
        mvc.perform(post("/api/v1/claims/eligibility").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"policyNumber\":\"ABC\",\"lossDate\":\"" + LocalDate.now() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.violations[0].code").value("INVALID_POLICY_NUMBER_FORMAT"));
    }

    @Test
    void createsClaimAndExposesAvailableActions() throws Exception {
        policies.save(new Policy("POL-2026-777001", "Lotus Healthcare", LineOfBusiness.PROPERTY, PolicyStatus.ACTIVE,
                new BigDecimal("1000"), "HKD", LocalDate.now().minusYears(1), LocalDate.now().plusYears(1),
                "Hong Kong", "M. Wong"));
        String body = """
                {"policyNumber":"POL-2026-777001",
                 "details":{"claimantName":"Lotus Healthcare","lossDate":"%s","lossCause":"WATER_DAMAGE",
                            "lossDescription":"Burst pipe flooded the ground floor","claimedAmount":2500.00,"currency":"HKD"},
                 "documents":[{"documentType":"CLAIM_FORM","fileName":"form.pdf","storageReference":"s3://x/form.pdf"}]}
                """.formatted(LocalDate.now().minusDays(1));
        mvc.perform(post("/api/v1/claims").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-User-Id", "ivy.initiator").header("X-User-Roles", "CLAIM_INITIATOR")
                        .header("Idempotency-Key", "ctl-test-1"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("PENDING_DOCUMENT_VERIFICATION"))
                .andExpect(jsonPath("$.missingDocuments.length()").value(3))
                .andExpect(jsonPath("$.availableActions[0]").value("WITHDRAW"));
    }

    @Test
    void wrongRoleGets403() throws Exception {
        mvc.perform(post("/api/v1/claims").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"policyNumber":"POL-2026-000001","details":{"claimantName":"A","lossDate":"2026-01-01",
                                 "lossCause":"FIRE","lossDescription":"Fire in the storeroom","claimedAmount":1,"currency":"SGD"}}
                                """)
                        .header("X-User-Id", "asha.assessor").header("X-User-Roles", "CLAIMS_ASSESSOR"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STAGE_ACCESS_DENIED"));
    }
}
