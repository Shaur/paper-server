package org.home.paper.server.service

import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event
import java.util.concurrent.CopyOnWriteArrayList

@Component
class SSEStreamComponent {

    private val emitters = mapOf<Channel, CopyOnWriteArrayList<SseEmitter>>(
        Channel.JOBS to CopyOnWriteArrayList(),
        Channel.PURGATORY to CopyOnWriteArrayList(),
    )

    fun register(channel: Channel): SseEmitter {
        val emitter = SseEmitter(0L)
        emitters.getValue(channel) += emitter
        emitter.onCompletion { emitters.getValue(channel) -= emitter }
        emitter.onTimeout { emitters.getValue(channel) -= emitter }

        return emitter
    }

    fun <T> broadcast(channel: Channel, items: List<T>) {
        emitters.getValue(channel).forEach { em ->
            runCatching {
                val data = event().name(channel.alias).data(items)
                em.send(data)
            }
                .onFailure { emitters.getValue(channel) -= em }
        }
    }

    fun <T> send(emitter: SseEmitter, channel: Channel, items: List<T>) {
        val data = event().name(channel.alias).data(items)
        runCatching { emitter.send(data) }
    }

    fun ping(channel: Channel) {
        emitters.getValue(channel).forEach { em ->
            runCatching { em.send(event().comment("ping")) }
                .onFailure { emitters.getValue(channel) -= em }
        }
    }

    enum class Channel(val alias: String) {
        JOBS("jobs"),
        PURGATORY("purgatoryItems")
    }
}