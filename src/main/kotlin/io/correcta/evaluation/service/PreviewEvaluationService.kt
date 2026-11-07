package io.correcta.evaluation.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.correcta.evaluation.clients.AssessmentClient
import io.correcta.evaluation.config.PreviewExecutionProperties
import io.correcta.evaluation.entities.PreviewExecution
import io.correcta.evaluation.entities.PreviewExecutionStatus
import io.correcta.evaluation.entities.PreviewExecutionTestCase
import io.correcta.evaluation.entities.PreviewExecutionTestCaseResult
import io.correcta.evaluation.entities.TestCaseResultStatus
import io.correcta.evaluation.messaging.evaluation.EvaluationMessaging
import io.correcta.evaluation.messaging.evaluation.models.DispatchWorkerRequest
import io.correcta.evaluation.messaging.events.models.EvaluationEvent
import io.correcta.evaluation.messaging.events.models.TestCaseExecutionResult
import io.correcta.evaluation.messaging.events.models.TestCaseTerminationReason
import io.correcta.evaluation.messaging.outbox.Outbox
import io.correcta.evaluation.models.enums.TestcaseType
import io.correcta.evaluation.models.request.TriggerEvaluationRequest
import io.correcta.evaluation.websocket.PreviewExecutionUpdates
import jakarta.validation.Validator
import java.time.Instant
import java.util.UUID
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Service

@Service
class PreviewEvaluationService(
    val assessmentClient: AssessmentClient,
    val outbox: Outbox,
    val redisTemplate: StringRedisTemplate,
    val objectMapper: ObjectMapper,
    val properties: PreviewExecutionProperties,
    val validator: Validator,
) {

    fun execute(request: TriggerEvaluationRequest) {
        validateRequest(request)

        val executionId = UUID.randomUUID().toString()

        if (!acquireWorkspaceLock(request.workspaceId, executionId)) {
            log.info("Ignoring run of workspace {}: another preview is still running.", request.workspaceId)

            return
        }

        try {
            val question = assessmentClient.getQuestion(
                assessmentId = request.assessmentId,
                questionId = request.questionId,
                language = request.language.uppercase(),
                types = listOf(TestcaseType.PUBLIC, TestcaseType.PRIVATE)
            )

            val now = Instant.now()

            val previewExecution = PreviewExecution(
                id = executionId,
                workspaceId = request.workspaceId,
                assessmentId = request.assessmentId,
                questionId = request.questionId,
                studentProfileId = request.studentProfileId,
                revision = request.revision,
                testCases = question.testcases
                    .sortedBy { it.position }
                    .map { PreviewExecutionTestCase(id = it.id, position = it.position, type = it.type) },
                status = PreviewExecutionStatus.QUEUED,
                createdAt = now,
                updatedAt = now,
            )

            savePreviewExecution(previewExecution)

            try {
                outbox.enqueue(
                    EvaluationMessaging.EXCHANGE,
                    EvaluationMessaging.DISPATCH_RUNNER_KEY,
                    DispatchWorkerRequest(
                        dispatcherId = executionId,
                        dispatchingType = request.type,
                        harness = question.harness,
                        sourceCode = request.sourceCode,
                        language = request.language,
                        testCases = question.testcases
                    )
                )
            } catch (exception: Exception) {
                runCatching { savePreviewExecution(previewExecution.copy(status = PreviewExecutionStatus.FAILED, updatedAt = Instant.now())) }

                throw exception
            }
        } catch (exception: Exception) {
            releaseWorkspaceLock(request.workspaceId, executionId)

            throw exception
        }
    }

    fun applyEvent(event: EvaluationEvent) {
        val preview = findPreviewExecution(event.dispatcherId)

        if (preview == null) {
            log.warn("Preview execution {} not found (expired?); skipping event #{}.", event.dispatcherId, event.sequenceNumber)

            return
        }

        val lastSequenceNumber = preview.lastSequenceNumber

        if (lastSequenceNumber != null && event.sequenceNumber <= lastSequenceNumber) {
            log.debug("Skipping event #{} of {}: already applied up to #{}.", event.sequenceNumber, preview.id, lastSequenceNumber)

            return
        }

        if (preview.status.isTerminal()) {
            log.warn("Skipping event #{} of {}: execution already {}.", event.sequenceNumber, preview.id, preview.status)

            return
        }

        val now = Instant.now()

        val updated = when (event) {
            is EvaluationEvent.ExecutionStarted,
            is EvaluationEvent.CompilationStarted -> preview.copy(status = PreviewExecutionStatus.RUNNING)

            is EvaluationEvent.CompilationCompleted -> preview.copy(
                status = PreviewExecutionStatus.RUNNING,
                compilationSucceeded = event.success,
                compilationMessage = event.compilerOutput,
            )

            is EvaluationEvent.TestCaseStarted -> preview.copy(
                status = PreviewExecutionStatus.RUNNING,
                testCaseResults = preview.testCaseResults.upsert(
                    PreviewExecutionTestCaseResult(
                        id = UUID.randomUUID().toString(),
                        testCaseId = event.testcaseId,
                        status = TestCaseResultStatus.RUNNING,
                        executionTimeMs = null,
                        memoryUsageBytes = null,
                        actualOutput = null,
                        errorMessage = null,
                        createdAt = now,
                        updatedAt = now,
                    )
                ),
            )

            is EvaluationEvent.TestCaseCompleted -> {
                val existing = preview.testCaseResults.firstOrNull { it.testCaseId == event.testcaseId }

                preview.copy(
                    testCaseResults = preview.testCaseResults.upsert(
                        PreviewExecutionTestCaseResult(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            testCaseId = event.testcaseId,
                            status = event.result.toStatus(),
                            executionTimeMs = event.result.executionTimeMs,
                            memoryUsageBytes = event.result.memoryUsageBytes,
                            actualOutput = event.result.stdout,
                            errorMessage = event.result.errorMessage(),
                            createdAt = existing?.createdAt ?: now,
                            updatedAt = now,
                        )
                    ),
                )
            }

            is EvaluationEvent.ExecutionCompleted -> preview.copy(status = PreviewExecutionStatus.COMPLETED)

            is EvaluationEvent.ExecutionFailed -> preview.copy(
                status = PreviewExecutionStatus.FAILED,
                errorMessage = event.errorMessage,
            )

            is EvaluationEvent.ExecutionCancelled -> preview.copy(status = PreviewExecutionStatus.CANCELLED)
        }.copy(lastSequenceNumber = event.sequenceNumber, updatedAt = now)

        savePreviewExecution(updated)

        if (updated.status.isTerminal()) {
            releaseWorkspaceLock(updated.workspaceId, updated.id)

            log.info("Preview execution {} ended: {}.", updated.id, updated.status)
        } else if (!renewWorkspaceLock(updated.workspaceId, updated.id)) {
            log.warn("Workspace lock of {} lost while preview execution {} runs.", updated.workspaceId, updated.id)
        }
    }

    /* The newest preview of the workspace, running or ended, while it is still kept in Redis. */
    fun findLatestPreviewExecution(workspaceId: String): PreviewExecution? =
        redisTemplate.opsForValue().get(latestPreviewKey(workspaceId))?.let(::findPreviewExecution)

    fun findPreviewExecution(executionId: String): PreviewExecution? =
        redisTemplate.opsForValue().get(previewExecutionKey(executionId))
            ?.let { objectMapper.readValue<PreviewExecution>(it) }

    fun savePreviewExecution(previewExecution: PreviewExecution) {
        val ttl = if (previewExecution.status.isTerminal()) properties.retainedTtl else properties.activeTtl

        redisTemplate.opsForValue().set(previewExecutionKey(previewExecution.id), objectMapper.writeValueAsString(previewExecution), ttl)
        pointLatestPreview(previewExecution, ttl)

        // Every instance relays it to the WebSocket sessions it holds (PreviewExecutionUpdates).
        runCatching {
            redisTemplate.convertAndSend(PreviewExecutionUpdates.CHANNEL, objectMapper.writeValueAsString(previewExecution))
        }.onFailure { log.warn("Failed to announce preview execution {}.", previewExecution.id, it) }
    }

    private fun pointLatestPreview(previewExecution: PreviewExecution, ttl: java.time.Duration) {
        val key = latestPreviewKey(previewExecution.workspaceId)

        if (previewExecution.status == PreviewExecutionStatus.QUEUED) {
            redisTemplate.opsForValue().set(key, previewExecution.id, ttl)

            return
        }

        val script = DefaultRedisScript(
            """
            if redis.call("get", KEYS[1]) == ARGV[1] then
                return redis.call("pexpire", KEYS[1], ARGV[2])
            else
                return 0
            end
            """.trimIndent(),
            Long::class.java
        )

        redisTemplate.execute(script, listOf(key), previewExecution.id, ttl.toMillis().toString())
    }

    fun acquireWorkspaceLock(workspaceId: String, executionId: String): Boolean {
        return redisTemplate.opsForValue().setIfAbsent(
            "lock:preview:execution:workspace:$workspaceId", executionId, properties.lockLease
        ) == true
    }

    fun renewWorkspaceLock(workspaceId: String, executionId: String): Boolean {
        val script = DefaultRedisScript(
            """
            if redis.call("get", KEYS[1]) == ARGV[1] then
                return redis.call("pexpire", KEYS[1], ARGV[2])
            else
                return 0
            end
            """.trimIndent(),
            Long::class.java
        )

        return redisTemplate.execute(
            script,
            listOf("lock:preview:execution:workspace:$workspaceId"),
            executionId,
            properties.lockLease.toMillis().toString()
        ) == 1L
    }

    fun releaseWorkspaceLock(workspaceId: String, executionId: String) {
        val script = DefaultRedisScript(
            """
            if redis.call("get", KEYS[1]) == ARGV[1] then
                return redis.call("del", KEYS[1])
            else
                return 0
            end
            """.trimIndent(),
            Long::class.java
        )

        redisTemplate.execute(script, listOf("lock:preview:execution:workspace:$workspaceId"), executionId)
    }

    private fun validateRequest(request: TriggerEvaluationRequest) {
        val violations = validator.validate(request)

        if (violations.isNotEmpty()) {
            throw IllegalArgumentException("Invalid request: ${violations.joinToString(", ") { "${it.propertyPath}: ${it.message}" }}")
        }

        if (properties.allowedLanguages.isNotEmpty() && properties.allowedLanguages.none { it.equals(request.language, ignoreCase = true) }) {
            throw IllegalArgumentException("Invalid request: unsupported language ${request.language}.")
        }
    }

    private fun previewExecutionKey(executionId: String) = "preview:execution:$executionId"

    private fun latestPreviewKey(workspaceId: String) = "preview:latest:workspace:$workspaceId"

    private fun PreviewExecutionStatus.isTerminal(): Boolean =
        this == PreviewExecutionStatus.COMPLETED ||
            this == PreviewExecutionStatus.FAILED ||
            this == PreviewExecutionStatus.CANCELLED

    private fun List<PreviewExecutionTestCaseResult>.upsert(result: PreviewExecutionTestCaseResult): MutableList<PreviewExecutionTestCaseResult> {
        val results = toMutableList()
        val index = results.indexOfFirst { it.testCaseId == result.testCaseId }

        if (index >= 0) results[index] = result else results += result

        return results
    }

    private fun TestCaseExecutionResult.toStatus(): TestCaseResultStatus = when (terminationReason) {
        TestCaseTerminationReason.TIME_LIMIT_EXCEEDED -> TestCaseResultStatus.TIME_LIMIT_EXCEEDED
        TestCaseTerminationReason.MEMORY_LIMIT_EXCEEDED -> TestCaseResultStatus.MEMORY_LIMIT_EXCEEDED
        TestCaseTerminationReason.OUTPUT_LIMIT_EXCEEDED,
        TestCaseTerminationReason.SIGNAL_TERMINATED -> TestCaseResultStatus.RUNTIME_ERROR
        TestCaseTerminationReason.INTERNAL_ERROR, null -> TestCaseResultStatus.INTERNAL_ERROR
        TestCaseTerminationReason.NORMAL -> when {
            exitCode != 0 -> TestCaseResultStatus.RUNTIME_ERROR
            outputMatched == false -> TestCaseResultStatus.WRONG_ANSWER
            else -> TestCaseResultStatus.PASSED
        }
    }

    private fun TestCaseExecutionResult.errorMessage(): String? = when (terminationReason) {
        TestCaseTerminationReason.OUTPUT_LIMIT_EXCEEDED -> "Output limit exceeded."
        TestCaseTerminationReason.SIGNAL_TERMINATED -> "Terminated by signal ${signalNumber ?: "unknown"}."
        TestCaseTerminationReason.NORMAL -> if (exitCode != 0) "Exited with code $exitCode." else null
        else -> null
    }?.let { reason -> if (stderr.isBlank()) reason else "$reason\n$stderr" }
        ?: stderr.ifBlank { null }

    companion object {
        private val log = LoggerFactory.getLogger(PreviewEvaluationService::class.java)
    }
}
