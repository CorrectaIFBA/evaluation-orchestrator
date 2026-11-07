package io.correcta.evaluation.service

import io.correcta.evaluation.messaging.events.models.EvaluationEvent
import io.correcta.evaluation.models.enums.EvaluationType
import io.correcta.evaluation.models.request.PaginationRequest
import io.correcta.evaluation.models.request.TriggerEvaluationRequest
import io.correcta.evaluation.models.response.GetEvaluationResponse
import io.correcta.evaluation.models.response.PagedResponse
import io.correcta.evaluation.repositories.EvaluationRepository
import io.correcta.evaluation.security.components.ScopeEvaluatorComponent
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class EvaluationService(
    val evaluationRepository: EvaluationRepository,
    val previewEvaluationService: PreviewEvaluationService,
    val scopeEvaluator: ScopeEvaluatorComponent,
) {

    @Transactional(readOnly = true)
    fun getEvaluations(pagination: PaginationRequest): PagedResponse<GetEvaluationResponse> {
        TODO("Not implemented")
    }

    @Cacheable(cacheNames = [EVALUATIONS_CACHE], key = "#evaluationId")
    @Transactional(readOnly = true)
    fun getEvaluation(evaluationId: String): GetEvaluationResponse {
        TODO("Not implemented")
    }

    @Transactional
    fun evaluate(request: TriggerEvaluationRequest) {
        when (request.type) {
            EvaluationType.PARTIAL -> previewEvaluationService.execute(request)
            EvaluationType.FINAL -> log.error("FINAL evaluation is not implemented yet. Request: $request")
        }
    }

    fun onEvaluationEvent(event: EvaluationEvent) {
        when (event.dispatchingType) {
            EvaluationType.PARTIAL -> previewEvaluationService.applyEvent(event)
            EvaluationType.FINAL -> log.error("FINAL evaluation is not implemented yet. Event: $event")
        }
    }

    @Transactional
    fun createEvaluation(): GetEvaluationResponse {
        TODO("Not implemented")
    }

    companion object {
        private val log: Logger = LoggerFactory.getLogger(EvaluationService::class.java)
        const val EVALUATIONS_CACHE = "evaluations"
    }
}
