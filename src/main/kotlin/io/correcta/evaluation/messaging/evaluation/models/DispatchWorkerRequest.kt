package io.correcta.evaluation.messaging.evaluation.models

import io.correcta.evaluation.models.enums.EvaluationType
import io.correcta.evaluation.models.response.clients.AssessmentQuestionTestcaseResponse

class DispatchWorkerRequest(
    val dispatcherId: String, // submission or preview execution id
    val dispatchingType: EvaluationType,

    val harness: String,
    val sourceCode: String,
    val language: String,

    val testCases: List<AssessmentQuestionTestcaseResponse>
)