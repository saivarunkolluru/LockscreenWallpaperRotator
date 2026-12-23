package com.cyclelock.wallpapers

import com.cyclelock.wallpapers.data.model.RotationMode
import com.cyclelock.wallpapers.domain.RotationSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class RotationSelectorTest {

    @Test
    fun returnsNullForEmptyPool() {
        val result = RotationSelector.selectNext(
            itemIds = emptyList(),
            mode = RotationMode.SHUFFLE,
            currentIndex = 0,
            lastWallpaperId = -1L
        )
        assertNull(result)
    }

    @Test
    fun singleItemPoolAlwaysReturnsThatItem() {
        val result = RotationSelector.selectNext(
            itemIds = listOf(42L),
            mode = RotationMode.SHUFFLE,
            currentIndex = 0,
            lastWallpaperId = 42L,
            avoidImmediateRepeat = true
        )
        assertNotNull(result)
        assertEquals(0, result?.index)
        assertEquals(42L, result?.wallpaperId)
    }

    @Test
    fun sequentialWrapsAroundCleanly() {
        val ids = listOf(10L, 20L, 30L)
        val first = RotationSelector.selectNext(ids, RotationMode.SEQUENTIAL, currentIndex = 0, lastWallpaperId = 10L)
        val second = RotationSelector.selectNext(ids, RotationMode.SEQUENTIAL, currentIndex = 1, lastWallpaperId = 20L)
        val wrapped = RotationSelector.selectNext(ids, RotationMode.SEQUENTIAL, currentIndex = 2, lastWallpaperId = 30L)

        assertEquals(20L, first?.wallpaperId)
        assertEquals(30L, second?.wallpaperId)
        assertEquals(10L, wrapped?.wallpaperId)
    }

    @Test
    fun sequentialSkipsExcludedBrokenWallpapers() {
        val ids = listOf(1L, 2L, 3L, 4L)
        val result = RotationSelector.selectNext(
            itemIds = ids,
            mode = RotationMode.SEQUENTIAL,
            currentIndex = 0,
            lastWallpaperId = 1L,
            excludedIds = setOf(2L)
        )
        assertEquals(2, result?.index)
        assertEquals(3L, result?.wallpaperId)
    }

    @Test
    fun shuffleAvoidsImmediateRepeatWhenPossible() {
        val ids = listOf(1L, 2L, 3L)
        val rng = Random(1234)
        repeat(50) {
            val result = RotationSelector.selectNext(
                itemIds = ids,
                mode = RotationMode.SHUFFLE,
                currentIndex = 0,
                lastWallpaperId = 2L,
                avoidImmediateRepeat = true,
                random = rng
            )
            assertNotNull(result)
            assertNotEquals(2L, result?.wallpaperId)
        }
    }

    @Test
    fun returnsNullWhenAllItemsExcluded() {
        val result = RotationSelector.selectNext(
            itemIds = listOf(1L, 2L),
            mode = RotationMode.SEQUENTIAL,
            currentIndex = 0,
            lastWallpaperId = 1L,
            excludedIds = setOf(1L, 2L)
        )
        assertNull(result)
    }
}
