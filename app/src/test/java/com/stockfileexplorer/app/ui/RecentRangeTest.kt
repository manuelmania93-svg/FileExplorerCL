package com.stockfileexplorer.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentRangeTest {
    @Test fun selectsBothDirectionsInDisplayOrder() {
        val shown = listOf("f", "a", "d", "b", "c")
        assertEquals(listOf("a", "d", "b"), pathsInInclusiveRange(shown, "a", "b"))
        assertEquals(listOf("a", "d", "b"), pathsInInclusiveRange(shown, "b", "a"))
        assertEquals(listOf("c"), pathsInInclusiveRange(shown, "c", "c"))
    }

    @Test fun missingEndpointsNeverSelectUnrelatedFiles() {
        assertTrue(pathsInInclusiveRange(listOf("a", "c"), "b", "c").isEmpty())
        assertTrue(pathsInInclusiveRange(listOf("a", "c"), "a", "b").isEmpty())
    }

    @Test fun pathsWithTheSameFilenameAreDistinct() {
        val shown = listOf("/one/photo.jpg", "/two/photo.jpg", "/three/photo.jpg")
        assertEquals(shown.drop(1), pathsInInclusiveRange(shown, shown[1], shown[2]))
    }
}
