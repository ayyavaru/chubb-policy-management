package com.chubb.policy.claims.application;

import com.chubb.policy.claims.eligibility.PolicyEligibilityRules;
import com.chubb.policy.claims.workflow.ClaimStateMachine;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(ClaimsProperties.class)
public class ClaimsConfiguration {

    /** Business dates (loss date, reported date, SLA) are evaluated in the APAC operations time zone. */
    @Bean
    Clock businessClock() {
        return Clock.system(ZoneId.of("Asia/Singapore"));
    }

    @Bean
    ClaimStateMachine claimStateMachine(ClaimsProperties properties) {
        return new ClaimStateMachine(properties.workflow().maxReworkCycles());
    }

    @Bean
    PolicyEligibilityRules policyEligibilityRules(ClaimsProperties properties) {
        return new PolicyEligibilityRules(
                properties.eligibility().lateNotificationDays(),
                properties.eligibility().postExpiryReportingDays());
    }
}
