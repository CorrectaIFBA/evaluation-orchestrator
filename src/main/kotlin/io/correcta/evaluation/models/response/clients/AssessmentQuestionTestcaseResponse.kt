package io.correcta.evaluation.models.response.clients

import io.correcta.evaluation.models.enums.TestcaseType

data class AssessmentQuestionTestcaseResponse(
    val id: String,
    val questionId: String,
    val position: Int,
    val input: String?,
    val expectedOutput: String?,
    val timeLimitSeconds: Int,
    val memoryLimitMB: Int,
    val type: TestcaseType,
    val createdAt: String,
    val updatedAt: String,
)
