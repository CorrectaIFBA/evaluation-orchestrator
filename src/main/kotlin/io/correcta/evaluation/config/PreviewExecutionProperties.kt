package io.correcta.evaluation.config

import java.time.Duration
import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("preview")
data class PreviewExecutionProperties(
    val lockLease: Duration = Duration.ofMinutes(2),
    val activeTtl: Duration = Duration.ofMinutes(10),
    val allowedLanguages: Set<String> = emptySet(),
)
