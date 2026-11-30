package org.home.paper.server.service.model

data class EventStreamState<T>(
    var lastSentItems: List<T> = listOf(),
    var quietTicks: Int = 0
) {
    fun updateLast(items: List<T>) {
        this.lastSentItems = items
        this.quietTicks = 0
    }

    fun incrementAndCheck(): Boolean {
        if (++quietTicks >= 15) {
            quietTicks = 0
            return true
        }

        return false
    }
}
