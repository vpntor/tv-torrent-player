package tvtp.node.routes

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchPageTest {

    @Test
    fun oneWhenPageIsNull() {
        assertEquals(1, searchPage(null))
    }

    @Test
    fun oneWhenPageIsZero() {
        assertEquals(1, searchPage(0))
    }

    @Test
    fun oneWhenPageIsNegative() {
        assertEquals(1, searchPage(-3))
    }

    @Test
    fun unchangedWhenPageIsTwo() {
        assertEquals(2, searchPage(2))
    }
}
