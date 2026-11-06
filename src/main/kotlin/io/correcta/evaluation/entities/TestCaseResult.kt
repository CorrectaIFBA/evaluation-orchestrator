package io.correcta.evaluation.entities

import jakarta.persistence.*
import java.math.BigDecimal
import java.time.Instant
import org.hibernate.annotations.UuidGenerator
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener

@Entity
@Table(
    name = "test_case_results",
    indexes = [
        Index(
            name = "idx_test_case_result_evaluation",
            columnList = "evaluation_id"
        ),
        Index(
            name = "uk_test_case_result_evaluation_testcase",
            columnList = "evaluation_id, test_case_id",
            unique = true
        )
    ]
)
class TestCaseResult(
    @Id
    @UuidGenerator(style = UuidGenerator.Style.TIME)
    var id: String? = null,

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(
        name = "evaluation_id",
        nullable = false,
        updatable = false
    )
    var evaluation: Evaluation,

    @Column(name = "test_case_id", nullable = false, updatable = false)
    var testCaseId: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: TestCaseResultStatus = TestCaseResultStatus.PENDING,

    @Column(name = "execution_time_ms")
    var executionTimeMs: Long? = null,

    @Column(name = "memory_usage_bytes")
    var memoryUsageBytes: Long? = null,

    @Column(name = "actual_output", columnDefinition = "TEXT")
    var actualOutput: String? = null,

    @Column(name = "error_message", columnDefinition = "TEXT")
    var errorMessage: String? = null,

    @Column(name = "score", precision = 10, scale = 2)
    var score: BigDecimal? = null,

    @Column(name = "max_score", nullable = false, precision = 10, scale = 2)
    var maxScore: BigDecimal,

    var startedAt: Instant? = null,

    var completedAt: Instant? = null
)