package org.home.paper.server.service

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

interface BroadcastingService {

    fun broadcastEvents()

    fun register(): SseEmitter
}