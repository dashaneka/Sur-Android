package io.github.rajnish.sur.data

import io.github.rajnish.sur.model.SurRepeatMode
import io.github.rajnish.sur.model.SurTrack
import kotlin.random.Random

class SurQueue(private val random: Random = Random.Default) {
    private var tracks: MutableList<SurTrack> = mutableListOf()
    private var order: MutableList<Int> = mutableListOf()
    var position: Int = -1
        private set
    var shuffle: Boolean = false
        private set
    var repeat: SurRepeatMode = SurRepeatMode.OFF
        private set

    val size: Int
        get() = order.size

    fun isEmpty(): Boolean = order.isEmpty()

    fun current(): SurTrack? {
        val idx = order.getOrNull(position) ?: return null
        return tracks.getOrNull(idx)
    }

    fun orderedTracks(): List<SurTrack> = order.mapNotNull { tracks.getOrNull(it) }

    fun setTracks(newTracks: List<SurTrack>, startIndex: Int = 0) {
        tracks = newTracks.toMutableList()
        if (tracks.isEmpty()) {
            order.clear()
            position = -1
            return
        }
        val clamped = startIndex.coerceIn(0, tracks.lastIndex)
        if (shuffle) {
            val rest = tracks.indices.filter { it != clamped }.shuffled(random)
            order = (listOf(clamped) + rest).toMutableList()
            position = 0
        } else {
            order = tracks.indices.toMutableList()
            position = clamped
        }
    }

    fun append(track: SurTrack) {
        val newIdx = tracks.size
        tracks.add(track)
        order.add(newIdx)
        if (position < 0) position = 0
    }

    fun insertNext(track: SurTrack) {
        val newIdx = tracks.size
        tracks.add(track)
        if (order.isEmpty() || position < 0) {
            order.add(newIdx)
            position = 0
        } else {
            val insertAt = (position + 1).coerceAtMost(order.size)
            order.add(insertAt, newIdx)
        }
    }

    fun move(fromOrderPos: Int, toOrderPos: Int): Boolean {
        if (fromOrderPos !in order.indices || toOrderPos !in order.indices || fromOrderPos == toOrderPos) {
            return false
        }
        val moved = order.removeAt(fromOrderPos)
        order.add(toOrderPos, moved)
        position = when {
            position == fromOrderPos -> toOrderPos
            fromOrderPos < position && toOrderPos >= position -> position - 1
            fromOrderPos > position && toOrderPos <= position -> position + 1
            else -> position
        }
        return true
    }

    fun removeAt(orderPos: Int): Boolean {
        if (orderPos !in order.indices || orderPos == position) return false
        order.removeAt(orderPos)
        if (orderPos < position) {
            position--
        }
        return true
    }

    fun replaceCurrent(updated: SurTrack) {
        val idx = order.getOrNull(position) ?: return
        if (idx in tracks.indices) {
            tracks[idx] = updated
        }
    }

    fun toggleShuffle(): Boolean {
        setShuffle(!shuffle)
        return shuffle
    }

    fun setShuffle(enabled: Boolean) {
        if (shuffle == enabled) return
        shuffle = enabled
        if (tracks.isEmpty()) return
        val currentIdx = order.getOrNull(position) ?: 0
        if (enabled) {
            val rest = tracks.indices.filter { it != currentIdx }.shuffled(random)
            order = (listOf(currentIdx) + rest).toMutableList()
            position = 0
        } else {
            order = tracks.indices.toMutableList()
            position = currentIdx
        }
    }

    fun cycleRepeat(): SurRepeatMode {
        repeat = repeat.next()
        return repeat
    }

    fun jumpTo(orderPos: Int): SurTrack? {
        if (orderPos !in order.indices) return null
        position = orderPos
        return current()
    }

    fun peekNext(manual: Boolean): Int {
        if (order.isEmpty() || position < 0) return -1
        if (!manual && repeat == SurRepeatMode.ONE) return position
        if (position + 1 < order.size) return position + 1
        if (repeat == SurRepeatMode.ALL || (manual && order.size > 1)) return 0
        return -1
    }

    fun advance(manual: Boolean): SurTrack? {
        val next = peekNext(manual)
        if (next < 0) return null
        position = next
        return current()
    }

    fun previous(): SurTrack? {
        if (order.isEmpty() || position < 0) return null
        position = when {
            position > 0 -> position - 1
            repeat == SurRepeatMode.ALL || order.size > 1 -> order.lastIndex
            else -> return null
        }
        return current()
    }

    fun canGoNext(): Boolean = peekNext(manual = true) >= 0
    fun canGoPrevious(): Boolean = order.size > 1
}
