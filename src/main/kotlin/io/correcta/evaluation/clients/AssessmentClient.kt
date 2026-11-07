package io.correcta.evaluation.clients

import io.correcta.evaluation.models.enums.TestcaseType
import io.correcta.evaluation.models.response.clients.AssessmentQuestionResponse
import org.springframework.cloud.openfeign.FeignClient
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam


@FeignClient(
    name = "assessment-service",
    url = "\${clients.assessment-service.url}"
)
interface AssessmentClient {

    @GetMapping("/api/v1/internal/assessments/{assessmentId}/questions/{questionId}")
    fun getQuestion(
        @PathVariable assessmentId: String,
        @PathVariable questionId: String,
        @RequestParam language: String,
        @RequestParam(required = false) types: List<TestcaseType>? = null
    ): AssessmentQuestionResponse

}
