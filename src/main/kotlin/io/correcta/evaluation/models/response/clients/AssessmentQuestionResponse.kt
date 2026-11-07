package io.correcta.evaluation.models.response.clients

data class AssessmentQuestionResponse(
    val id: String,
    val assessmentId: String,
    val language: String,
    val harness: String,
    val testcases: List<AssessmentQuestionTestcaseResponse>,
)
