package com.rm.interchange.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TableTest {
    private class Row(val id: Int, val profit: Int?)

    @Test
    fun blanksGoLastEitherWayAndEqualsKeepTheirOrder() {
        val rows = listOf(Row(1, 5), Row(2, null), Row(3, 9), Row(4, 5))
        assertEquals(listOf(1, 4, 3, 2), sortedRows(rows, false) { it.profit }.map { it.id })
        assertEquals(listOf(3, 1, 4, 2), sortedRows(rows, true) { it.profit }.map { it.id })
    }

    @Test
    fun heldRowsStayPutWhileTheirFiguresChange() {
        val held = HeldOrder<Row> { it.id }
        val sort = { r: List<Row> -> sortedRows(r, true) { it.profit } }
        assertEquals(listOf(2, 1, 3), held.take(listOf(Row(1, 5), Row(2, 9), Row(3, 1)), sort).map { it.id })
        // One's sold and one's bought.
        val later = listOf(Row(1, 50), Row(3, 60), Row(4, 99))
        assertEquals(listOf(1, 3, 4), held.take(later, null).map { it.id })
        assertEquals(listOf(4, 3, 1), held.take(later, sort).map { it.id })
    }

    @Test
    fun namesSortByTheirNumbers() {
        assertEquals(listOf("Bus 1", "Train 2", "train 10", "Train 10b"), listOf("train 10", "Train 10b", "Bus 1", "Train 2").sortedBy { ListName(it) })
    }

    @Test
    fun sortsAreKept() {
        val sorts = mapOf("Vehicles" to TableSort("profit", true), "Industries" to TableSort("name"))
        assertEquals(sorts, TableSort.read(TableSort.write(sorts)))
        assertTrue(TableSort.read("").isEmpty())
        assertEquals(mapOf("A" to TableSort("b")), TableSort.read("A:b:up;C:d;::"))
    }
}
