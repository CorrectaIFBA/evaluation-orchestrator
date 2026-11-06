package io.correcta.evaluation.repositories

import io.correcta.evaluation.entities.Evaluation
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.stereotype.Repository

@Repository
interface EvaluationRepository : JpaRepository<Evaluation, String>, JpaSpecificationExecutor<Evaluation>
