package io.correcta.evaluation.entities

import java.time.Instant

data class PreviewExecution(
    val id: String,
    val workspaceId: String,
    val assessmentId: String,
    val questionId: String,
    val studentProfileId: String,
    val revision: Long,
    val compilationMessage: String? = null,
    val testCaseResults: MutableList<PreviewExecutionTestCaseResult> = mutableListOf(),
    val status: PreviewExecutionStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
)
