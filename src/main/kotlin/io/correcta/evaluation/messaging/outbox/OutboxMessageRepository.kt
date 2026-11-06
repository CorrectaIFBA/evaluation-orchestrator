package io.correcta.evaluation.messaging.outbox

import org.springframework.data.jpa.repository.JpaRepository

interface OutboxMessageRepository : JpaRepository<OutboxMessage, String>
