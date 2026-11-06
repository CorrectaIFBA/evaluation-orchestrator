package io.correcta.evaluation.controllers.impl

import io.correcta.evaluation.controllers.EvaluationsController
import io.correcta.evaluation.models.request.PaginationRequest
import io.correcta.evaluation.models.response.GetEvaluationResponse
import io.correcta.evaluation.models.response.PagedResponse
import io.correcta.evaluation.service.EvaluationService
import org.springframework.web.bind.annotation.RestController

@RestController
class EvaluationsControllerImpl(
    val evaluationService: EvaluationService
) : EvaluationsController {

    override fun getEvaluations(pagination: PaginationRequest): PagedResponse<GetEvaluationResponse> {
        return evaluationService.getEvaluations(pagination)
    }

    override fun getEvaluation(evaluationId: String): GetEvaluationResponse {
        return evaluationService.getEvaluation(evaluationId)
    }

    override fun createEvaluation(): GetEvaluationResponse {
        return evaluationService.createEvaluation()
    }
}
