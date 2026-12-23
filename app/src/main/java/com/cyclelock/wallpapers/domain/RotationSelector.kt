package com.cyclelock.wallpapers.domain

import com.cyclelock.wallpapers.data.model.RotationMode
import kotlin.random.Random

/**
 * Pure Kotlin selection helper for picking the next wallpaper index from a pool.
 * Keeps business rules independent from Android framework classes for reliable unit testing.
 */
object RotationSelector {

    data class SelectionResult(
        val index: Int,
        val wallpaperId: Long
    )

    fun selectNext(
        itemIds: List<Long>,
        mode: RotationMode,
        currentIndex: Int,
        lastWallpaperId: Long,
        avoidImmediateRepeat: Boolean = true,
        excludedIds: Set<Long> = emptySet(),
        random: Random = Random.Default
    ): SelectionResult? {
        if (itemIds.isEmpty()) return null

        val candidateIndices = itemIds.indices.filter { itemIds[it] !in excludedIds }
        if (candidateIndices.isEmpty()) return null

        if (candidateIndices.size == 1) {
            val idx = candidateIndices.first()
            return SelectionResult(index = idx, wallpaperId = itemIds[idx])
        }

        return when (mode) {
            RotationMode.SEQUENTIAL -> {
                val safeStart = currentIndex.coerceIn(0, itemIds.size - 1)
                val nextIdx = (1..itemIds.size)
                    .map { offset -> (safeStart + offset) % itemIds.size }
                    .firstOrNull { idx -> itemIds[idx] !in excludedIds }
                    ?: candidateIndices.first()
                SelectionResult(index = nextIdx, wallpaperId = itemIds[nextIdx])
            }

            RotationMode.SHUFFLE -> {
                val filtered = if (avoidImmediateRepeat) {
                    candidateIndices.filter { itemIds[it] != lastWallpaperId }
                } else {
                    candidateIndices
                }
                val pool = filtered.ifEmpty { candidateIndices }
                val pickedIdx = pool[random.nextInt(pool.size)]
                SelectionResult(index = pickedIdx, wallpaperId = itemIds[pickedIdx])
            }
        }
    }
}
