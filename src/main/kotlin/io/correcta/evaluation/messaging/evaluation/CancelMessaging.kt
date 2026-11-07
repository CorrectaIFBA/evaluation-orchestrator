package io.correcta.evaluation.messaging.evaluation

import org.springframework.amqp.core.FanoutExchange
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

object CancelMessaging {
    const val EXCHANGE = "correcta.evaluations.cancel"
}

@Configuration
class CancelMessagingConfig {

    @Bean
    fun cancelExchange(): FanoutExchange = FanoutExchange(CancelMessaging.EXCHANGE, true, false)
}

data class CancelDispatchRequest(val dispatcherId: String)
