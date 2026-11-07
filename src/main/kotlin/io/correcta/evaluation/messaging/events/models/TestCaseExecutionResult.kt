package io.correcta.evaluation.messaging.events.models

data class TestCaseExecutionResult(
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val executionTimeMs: Long,
    val memoryUsageBytes: Long,
    val terminationReason: TestCaseTerminationReason?,
    val signalNumber: Int?,
    val outputMatched: Boolean?,
)

enum class TestCaseTerminationReason {
    NORMAL,
    TIME_LIMIT_EXCEEDED,
    MEMORY_LIMIT_EXCEEDED,
    OUTPUT_LIMIT_EXCEEDED,
    SIGNAL_TERMINATED,
    INTERNAL_ERROR,
}
