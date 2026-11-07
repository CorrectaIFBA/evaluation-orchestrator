package io.correcta.evaluation.service

import com.fasterxml.jackson.databind.ObjectMapper
import io.correcta.evaluation.clients.AssessmentClient
import io.correcta.evaluation.config.PreviewExecutionProperties
import io.correcta.evaluation.entities.PreviewExecution
import io.correcta.evaluation.entities.PreviewExecutionStatus
import io.correcta.evaluation.messaging.evaluation.EvaluationMessaging
import io.correcta.evaluation.messaging.evaluation.models.DispatchWorkerRequest
import io.correcta.evaluation.messaging.outbox.Outbox
import io.correcta.evaluation.models.enums.TestcaseType
import io.correcta.evaluation.models.request.TriggerEvaluationRequest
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
            log.warn("Failed to acquire workspace lock for workspace: {}", request.workspaceId)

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

    fun savePreviewExecution(previewExecution: PreviewExecution) {
        redisTemplate.opsForValue().set(
            "preview:execution:${previewExecution.id}",
            objectMapper.writeValueAsString(previewExecution),
            properties.activeTtl
        )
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

    companion object {
        private val log = LoggerFactory.getLogger(PreviewEvaluationService::class.java)
    }
}
