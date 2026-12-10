package com.pnkx.ai.runtime;

/**
 * Terminal outcome of one run. Usage distinguishes model-reported values from estimates;
 * providers that do not report usage stay UNKNOWN instead of being recorded as free.
 */
public record AgentRunResult(String runId, Status status, String text, String errorCode, AgentRunUsage usage) {

    public enum Status { SUCCEEDED, FAILED, CANCELLED, TIMEOUT }

    public enum UsageSource { MODEL_REPORTED, ESTIMATED, UNKNOWN }

    public record AgentRunUsage(Long inputTokens, Long outputTokens, UsageSource usageSource) {
        public AgentRunUsage {
            if (usageSource == null) usageSource = UsageSource.UNKNOWN;
            if (usageSource == UsageSource.MODEL_REPORTED && (inputTokens == null || outputTokens == null)) {
                usageSource = UsageSource.UNKNOWN;
            }
        }

        public static AgentRunUsage unknown() {
            return new AgentRunUsage(null, null, UsageSource.UNKNOWN);
        }

        public AgentRunUsage plus(AgentRunUsage other) {
            if (other == null || other.usageSource == UsageSource.UNKNOWN) return this;
            if (this.usageSource == UsageSource.UNKNOWN) return other;
            return new AgentRunUsage(
                    nz(inputTokens) + nz(other.inputTokens),
                    nz(outputTokens) + nz(other.outputTokens),
                    usageSource == UsageSource.MODEL_REPORTED && other.usageSource == UsageSource.MODEL_REPORTED
                            ? UsageSource.MODEL_REPORTED
                            : UsageSource.ESTIMATED);
        }

        private static long nz(Long value) { return value == null ? 0L : value; }
    }
}
