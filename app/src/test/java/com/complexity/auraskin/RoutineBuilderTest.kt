package com.complexity.auraskin

import com.complexity.auraskin.data.Answers
import com.complexity.auraskin.data.Family
import com.complexity.auraskin.data.Goal
import com.complexity.auraskin.data.Moment
import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.RoutineBuilder
import com.complexity.auraskin.data.SkinType
import com.complexity.auraskin.data.Step
import com.complexity.auraskin.data.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineBuilderTest {

    private fun product(id: String, step: Step, vararg ingredients: String, certified: Boolean = false) =
        Product(id, "Produit $id", "Marque", Family.FACE, step, "spa", certified, false, emptyList(),
            ingredients.toList(), "", "")

    @Test
    fun `une routine visage du matin suit les quatre étapes dans l'ordre`() {
        val products = listOf(
            product("1", Step.FACE_CLEANSER, "aqua"),
            product("2", Step.SERUM, "aqua"),
            product("3", Step.FACE_CREAM, "aqua"),
            product("4", Step.SUNSCREEN, "zinc oxide"),
            product("5", Step.MASK, "kaolin"),
        )
        val routine = RoutineBuilder.build(products, Answers(Zone.FACE, SkinType.DRY, Goal.HYDRATE, Moment.MORNING))
        assertEquals(listOf(Step.FACE_CLEANSER, Step.SERUM, Step.FACE_CREAM, Step.SUNSCREEN), routine.map { it.step })
    }

    @Test
    fun `une peau sensible écarte les produits parfumés`() {
        val products = listOf(
            product("parfume", Step.FACE_CREAM, "aqua", "parfum", "linalool", "aloe barbadensis"),
            product("doux", Step.FACE_CREAM, "aqua", "calendula officinalis"),
        )
        val routine = RoutineBuilder.build(products, Answers(Zone.FACE, SkinType.SENSITIVE, Goal.SOOTHE))
        assertEquals("doux", routine.single().product.id)
        assertTrue(routine.single().reason.contains("calendula"))
    }

    @Test
    fun `bio certifié seulement garde un certifié quand il en existe un`() {
        val products = listOf(
            product("riche", Step.SHAMPOO, "aloe", "hyaluronic acid", "glycerin"),
            product("certifie", Step.SHAMPOO, "aqua", certified = true),
        )
        val answers = Answers(Zone.HAIR, SkinType.DRY, Goal.HYDRATE, certifiedOnly = true)
        assertEquals("certifie", RoutineBuilder.build(products, answers).first().product.id)
    }

    @Test
    fun `une étape sans produit est simplement sautée`() {
        val routine = RoutineBuilder.build(
            listOf(product("1", Step.SHAMPOO, "aqua")),
            Answers(Zone.HAIR, SkinType.OILY, Goal.PURIFY),
        )
        assertEquals(listOf(Step.SHAMPOO), routine.map { it.step })
    }
}
