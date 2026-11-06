package io.correcta.evaluation.entities

import jakarta.persistence.*
import java.time.Instant
import org.hibernate.annotations.UuidGenerator
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener

@Entity
@Table(name = "evaluations", indexes = [Index(name = "idx_evaluations_submission_id", columnList = "submission_id")])
@EntityListeners(AuditingEntityListener::class)
class Evaluation(
    @Id @UuidGenerator(style = UuidGenerator.Style.TIME)
    var id: String? = null,

    @Column(name = "submission_id", nullable = false, updatable = false)
    var submissionId: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: EvaluationStatus,

    @Column(nullable = false, updatable = false)
    var automatedScore: Double,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: Instant? = null,

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: Instant? = null
)
