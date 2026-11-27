package com.opendriftcorrect.app.data.model

internal class BatteryRefreshQueue {
    class Batch(val deviceIds: List<Int>, val onUpdated: List<() -> Unit>)

    private val pendingIds = LinkedHashSet<Int>()
    private val pendingCallbacks = ArrayList<() -> Unit>()
    private var running = false

    @Synchronized
    fun request(deviceIds: List<Int>, onUpdated: () -> Unit): Boolean {
        pendingIds.addAll(deviceIds)
        pendingCallbacks.add(onUpdated)
        if (running) return false
        running = true
        return true
    }

    @Synchronized
    fun nextBatch(): Batch? {
        if (pendingIds.isEmpty()) return null
        val batch = Batch(pendingIds.toList(), pendingCallbacks.toList())
        pendingIds.clear()
        pendingCallbacks.clear()
        return batch
    }

    @Synchronized
    fun onWorkerStopped(): Boolean {
        if (pendingIds.isEmpty()) {
            running = false
            return false
        }
        return true
    }

    @Synchronized
    fun abandonWorker() {
        running = false
    }
}
