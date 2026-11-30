package org.home.paper.server.service.impl

import org.home.paper.server.service.BroadcastingService
import org.home.paper.server.service.SSEStreamComponent
import org.home.paper.server.service.SSEStreamComponent.Channel
import org.home.paper.server.service.model.EventStreamState
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

abstract class AbstractBroadcastingService<T>(
    private val streamer: SSEStreamComponent,
    private val channel: Channel,
) : BroadcastingService {

    private var state = EventStreamState<T>()

    @Scheduled(fixedRate = 2000)
    override fun broadcastEvents() {
        val items = getAll()
        if (items == state.lastSentItems) {
            if (state.incrementAndCheck()) {
                streamer.ping(channel)
            }
            return
        }

        state.markSent(items)
        streamer.broadcast(channel, items)
    }

    override fun register(): SseEmitter {
        val emitter = streamer.register(channel)
        streamer.send(emitter, channel, getAll())
        return emitter
    }

    abstract fun getAll(): List<T>

}