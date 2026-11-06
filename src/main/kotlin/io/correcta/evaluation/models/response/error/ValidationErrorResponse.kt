package io.correcta.evaluation.models.response.error

data class ValidationErrorResponse(
    val message: String,
    val errors: Map<String, String>
)