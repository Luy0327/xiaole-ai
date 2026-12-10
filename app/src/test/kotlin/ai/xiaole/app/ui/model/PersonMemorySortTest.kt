package ai.xiaole.app.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PersonMemorySortTest {
    private fun card(
        id: String,
        name: String,
        weight: Int,
        count: Int,
        updatedAt: Long,
        relation: String = "",
        address: String = "",
        note: String = "",
    ) = PersonCardUi(
        userId = id,
        displayName = name,
        addressName = address,
        relationLabel = relation,
        note = note,
        weight = weight,
        band = "familiar",
        weightSource = "auto",
        memoryCount = count,
        updatedAt = updatedAt,
    )

    private val cards = listOf(
        card("local", "小林", weight = 40, count = 12, updatedAt = 100L, relation = "恋人"),
        card("u-2", "阿哲", weight = 80, count = 3, updatedAt = 300L, address = "老板"),
        card("u-3", "Mira", weight = 20, count = 7, updatedAt = 200L, note = "老同学"),
    )

    @Test
    fun sortsByWeightRecentMemoryAndName() {
        assertEquals(
            listOf("u-2", "local", "u-3"),
            filterAndSortPeople(cards, "", PersonSortUi.Weight).map { it.userId },
        )
        assertEquals(
            listOf("u-2", "u-3", "local"),
            filterAndSortPeople(cards, "", PersonSortUi.Recent).map { it.userId },
        )
        assertEquals(
            listOf("local", "u-3", "u-2"),
            filterAndSortPeople(cards, "", PersonSortUi.Memory).map { it.userId },
        )
        assertEquals(
            listOf("Mira", "小林", "阿哲"),
            filterAndSortPeople(cards, "", PersonSortUi.Name).map { it.displayTitle },
        )
    }

    @Test
    fun searchesNameAddressRelationNoteAndUserId() {
        assertEquals(listOf("u-2"), filterAndSortPeople(cards, "老板", PersonSortUi.Weight).map { it.userId })
        assertEquals(listOf("local"), filterAndSortPeople(cards, "恋", PersonSortUi.Weight).map { it.userId })
        assertEquals(listOf("u-3"), filterAndSortPeople(cards, "老同学", PersonSortUi.Weight).map { it.userId })
        assertEquals(listOf("u-3"), filterAndSortPeople(cards, "mira", PersonSortUi.Weight).map { it.userId })
        assertEquals(listOf("u-2"), filterAndSortPeople(cards, "u-2", PersonSortUi.Weight).map { it.userId })
    }

    @Test
    fun blankQueryKeepsEveryCard() {
        assertEquals(3, filterAndSortPeople(cards, "   ", PersonSortUi.Weight).size)
    }
}
