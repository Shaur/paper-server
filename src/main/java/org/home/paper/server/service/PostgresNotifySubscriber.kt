package org.home.paper.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import org.postgresql.PGConnection
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.sql.Connection
import java.sql.DriverManager

@Component
class PostgresNotifySubscriber(
    private val properties: DataSourceProperties, private val handler: NotifyHandler
) {

    companion object {
        private const val EVENT_CHANNEL_NAME = "paper_events"
    }

    private var connection: Connection? = null

    @Scheduled(fixedRate = 500)
    fun pull() {
        val notifications = runCatching {
            ensureConnected().unwrap(PGConnection::class.java).notifications ?: emptyArray()
        }
            .onFailure {
                runCatching { connection?.close() }
                connection = null
            }
            .getOrDefault(emptyArray())

        notifications.filter { it.name == EVENT_CHANNEL_NAME }
            .forEach { handler.handle(it.parameter) }
    }

    private fun ensureConnected(): Connection {
        if (connection?.isClosed != false) {
            val rawConnection = DriverManager.getConnection(properties.url, properties.username, properties.password)
            rawConnection.createStatement().use { statement ->
                statement.executeUpdate("LISTEN $EVENT_CHANNEL_NAME")
            }

            connection = rawConnection
        }

        return connection!!
    }
}

interface NotifyHandler {

    fun handle(payload: String)

}

@Component
class DefaultNotifyHandler(
    private val jobService: JobService,
    private val purgatoryService: PurgatoryService
) : NotifyHandler {

    companion object {
        private const val JOBS_EVENT_CHANNEL = "job"
        private const val PURGATORY_EVENT_CHANNEL = "purgatory"
    }

    private val log = KotlinLogging.logger {}

    override fun handle(payload: String) {
        when (payload) {
            JOBS_EVENT_CHANNEL -> {
                jobService.broadcastEvents()
            }
            PURGATORY_EVENT_CHANNEL -> {
                purgatoryService.broadcastEvents()
            }
            else -> {
                log.warn { "unknown payload: $payload" }
            }
        }
    }
}