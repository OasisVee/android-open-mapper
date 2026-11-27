package com.opendriftcorrect.app.data.model

internal class BatteryState {
    private val percents = HashMap<Int, Int>()
    private val generations = HashMap<Int, Long>()

    @Synchronized
    fun generationOf(id: Int): Long = generations[id] ?: 0L

    @Synchronized
    fun onDeviceRemoved(id: Int) {
        generations[id] = generationOf(id) + 1
        percents.remove(id)
    }

    @Synchronized
    fun onQueryResult(id: Int, percent: Int?, generation: Long): Boolean {
        if (generation != generationOf(id)) return false
        if (percent == null) return false
        return percents.put(id, percent) != percent
    }

    @Synchronized
    fun percentOf(id: Int): Int? = percents[id]
}
