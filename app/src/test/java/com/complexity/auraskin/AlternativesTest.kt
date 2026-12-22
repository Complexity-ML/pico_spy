package com.complexity.auraskin

import com.complexity.auraskin.content.AlternativesGuide
import com.complexity.auraskin.data.Alternatives
import com.complexity.auraskin.data.Answers
import com.complexity.auraskin.data.Criterion
import com.complexity.auraskin.data.Family
import com.complexity.auraskin.data.Goal
import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.SkinType
import com.complexity.auraskin.data.Step
import com.complexity.auraskin.data.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlternativesTest {

    private val answers = Answers(Zone.FACE, SkinType.DRY, Goal.HYDRATE)

    private fun cream(id: String, ambiance: String, vararg ingredients: String, vegan: Boolean = false) =
        Product(id, "Crème $id", "Marque", Family.FACE, Step.FACE_CREAM, ambiance, false, vegan, emptyList(),
            ingredients.toList(), "", "")

    private val creams = listOf(
        cream("1", "karite", "butyrospermum parkii butter", "parfum"),
        cream("2", "aloe_vera", "aloe barbadensis leaf juice", "glycerin", vegan = true),
        cream("3", "aloe_vera", "aloe barbadensis leaf juice"),
        cream("4", "spa", "aqua"),
    )

    @Test
    fun `sans parfum écarte les produits parfumés`() {
        assertFalse(Alternatives.matches(creams[0], Criterion.FRAGRANCE_FREE))
        assertTrue(Alternatives.matches(creams[1], Criterion.FRAGRANCE_FREE))
    }

    @Test
    fun `les ingrédients proposés sont les plus fréquents, sans le spa générique`() {
        assertEquals(listOf("aloe_vera", "karite"), Alternatives.ingredients(creams))
    }

    @Test
    fun `le classement met d'abord le produit le plus adapté`() {
        // Peau sèche + hydratation : aloe + glycérine l'emporte.
        assertEquals("2", Alternatives.rank(creams, answers).first().id)
    }

    @Test
    fun `le guide propose les critères puis affiche les résultats`() {
        val guide = AlternativesGuide(creams, 0, Step.FACE_CREAM, answers)
        val choices = guide.question!!.choices
        assertEquals("Best match for me (4)", choices.first())
        assertTrue("Vegan (1)" in choices)
        guide.choose(choices.indexOf("A specific ingredient"))
        guide.choose(guide.question!!.choices.indexOf("Aloe vera (2)"))
        assertNull(guide.question)
        assertEquals(listOf("2", "3"), guide.results.map { it.id })
        assertEquals("Aloe vera", guide.filterLabel)
    }
}
