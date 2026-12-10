package com.chubb.policy.claims.application;

import com.chubb.policy.claims.workflow.WorkflowStage;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

/** All tunables of the claims module, bound from the {@code claims.*} block in application.yml. */
@ConfigurationProperties(prefix = "claims")
public record ClaimsProperties(@DefaultValue Workflow workflow,
                               @DefaultValue Eligibility eligibility,
                               @DefaultValue Events events) {

    public record Workflow(
            @DefaultValue("3") int maxReworkCycles,
            /** Approvals above this amount require CLAIMS_MANAGER. Same nominal value for all currencies. */
            @DefaultValue("500000") BigDecimal approvalAuthorityLimit,
            @DefaultValue("30") int reopenWindowDays,
            /** Target turnaround per stage; used to stamp a due-by time on work items. */
            Map<WorkflowStage, Duration> stageSla) {

        public Duration slaFor(WorkflowStage stage) {
            return stageSla == null ? Duration.ofHours(48) : stageSla.getOrDefault(stage, Duration.ofHours(48));
        }
    }

    public record Eligibility(
            @DefaultValue("30") int lateNotificationDays,
            @DefaultValue("90") int postExpiryReportingDays) {}

    public record Events(
            @DefaultValue("false") boolean kafkaEnabled,
            @DefaultValue("chubb.claims.lifecycle.v1") String lifecycleTopic,
            @DefaultValue("chubb.claims.work-items.v1") String workItemTopic,
            @DefaultValue("100") int relayBatchSize,
            @DefaultValue("10") int relayMaxAttempts,
            @DefaultValue("3") int topicPartitions,
            @DefaultValue("1") short topicReplicas) {}
}
