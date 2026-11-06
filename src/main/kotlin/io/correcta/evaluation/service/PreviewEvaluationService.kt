package io.correcta.evaluation.service

import io.correcta.evaluation.clients.AssessmentClient
import io.correcta.evaluation.entities.EvaluationStatus
import io.correcta.evaluation.entities.PreviewExecution
import io.correcta.evaluation.exceptions.ConflictException
import io.correcta.evaluation.messaging.evaluation.EvaluationMessaging
import io.correcta.evaluation.messaging.evaluation.models.DispatchWorkerRequest
import io.correcta.evaluation.messaging.outbox.Outbox
import io.correcta.evaluation.models.enums.TestcaseType
import io.correcta.evaluation.models.request.PaginationRequest
import io.correcta.evaluation.models.request.TriggerEvaluationRequest
import io.correcta.evaluation.models.response.GetEvaluationResponse
import io.correcta.evaluation.models.response.PagedResponse
import io.correcta.evaluation.repositories.EvaluationRepository
import io.correcta.evaluation.security.components.ScopeEvaluatorComponent
import jakarta.validation.Validator
import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.cache.annotation.Cacheable
import org.springframework.data.redis.connection.ReturnType
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PreviewEvaluationService(
    val assessmentClient: AssessmentClient,
    val outbox: Outbox,
    val redisTemplate: RedisTemplate<String, Any>,
    val validator: Validator,
) {
    /*
     steps:
      - validate request and data per type
      - don't create evaluation entity, but create a temporary cache entry with status PENDING
      - find testcases in assessment-service, and publish to evaluation queue
      - llm stuff not implemented/defined yet
      - await for kafka events with results to manage evaluation status and score
     */
    fun execute(request: TriggerEvaluationRequest) {
        validateRequest(request)

        val executionId = UUID.randomUUID().toString()

        if (!acquireWorkspaceLock(request.workspaceId, executionId)) {
            throw ConflictException("An execution is already in progress.")
        }

        try {
            val testCases = assessmentClient.getTestcases(
                assessmentId = request.assessmentId,
                questionId = request.questionId,
                types = listOf(TestcaseType.PUBLIC)
            )

            val now = Instant.now()

            val previewExecution = PreviewExecution(
                id = executionId,
                workspaceId = request.workspaceId,
                assessmentId = request.assessmentId,
                questionId = request.questionId,
                studentProfileId = request.studentProfileId,
                status = EvaluationStatus.QUEUED,
                createdAt = now,
                updatedAt = now,
            )

            savePreviewExecution(previewExecution)

            outbox.enqueue(
                EvaluationMessaging.EXCHANGE,
                EvaluationMessaging.DISPATCH_RUNNER_KEY,
                DispatchWorkerRequest(
                    dispatcherId = executionId,
                    dispatchingType = request.type,
                    sourceCode = request.sourceCode,
                    language = request.language,
                    testCases = testCases
                )
            )
        } catch (exception: Exception) {
            releaseWorkspaceLock(request.workspaceId, executionId)
            throw exception
        }
    }

    fun savePreviewExecution(previewExecution: PreviewExecution) {
        val executionId = previewExecution.id
        val workspaceId = previewExecution.workspaceId

        redisTemplate.opsForValue().set("preview_id:workspace:${workspaceId}", executionId)
        redisTemplate.opsForValue().set("preview:execution:$executionId", previewExecution)
    }

    fun acquireWorkspaceLock(workspaceId: String, executionId: String): Boolean {
        val lockKey = "lock:preview:execution:workspace:$workspaceId"
        val acquired = redisTemplate.opsForValue().setIfAbsent(
            lockKey, executionId, Duration.ofMinutes(2)
        )

        if (acquired == true)
            redisTemplate.expire(lockKey, Duration.ofMinutes(2))

        return acquired == true
    }

    fun releaseWorkspaceLock(workspaceId: String, executionId: String) {
        val lockKey = "lock:preview:execution:workspace:$workspaceId"
        val script = """
            if redis.call("get", KEYS[1]) == ARGV[1] then
                return redis.call("del", KEYS[1])
            else
                return 0
            end
        """.trimIndent()

        redisTemplate.execute<Long> { connection ->
            connection.eval(
                script.toByteArray(),
                ReturnType.INTEGER,
                1,
                lockKey.toByteArray(),
                executionId.toByteArray()
            )
        }
    }

    private fun validateRequest(request: TriggerEvaluationRequest) {
        val violations = validator.validate(request)

        if (violations.isNotEmpty()) {
            throw IllegalArgumentException("Invalid request: ${violations.joinToString(", ") { "${it.propertyPath}: ${it.message}" }}")
        }
    }

    companion object {
        private val log: Logger = LoggerFactory.getLogger(PreviewEvaluationService::class.java)
        const val EVALUATIONS_CACHE = "evaluations"
    }
}
