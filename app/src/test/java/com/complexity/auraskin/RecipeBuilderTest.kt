package com.complexity.auraskin

import com.complexity.auraskin.data.Answers
import com.complexity.auraskin.data.Family
import com.complexity.auraskin.data.Goal
import com.complexity.auraskin.data.Moment
import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.RecipeBuilder
import com.complexity.auraskin.data.RoutineStep
import com.complexity.auraskin.data.SkinType
import com.complexity.auraskin.data.Step
import com.complexity.auraskin.data.Zone
import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeBuilderTest {

    private fun step(step: Step, name: String, ambiance: String, brand: String = "") = RoutineStep(
        step,
        Product(name, name, brand, Family.FACE, step, ambiance, false, false, emptyList(), emptyList(), "", ""),
        "",
    )

    @Test
    fun `la recette liste chaque ingrédient principal une seule fois et garde l'ordre de la routine`() {
        val routine = listOf(
            step(Step.FACE_CLEANSER, "Gel", "aloe_vera", brand = "Cattier"),
            step(Step.SERUM, "Sérum", "argan"),
            step(Step.FACE_CREAM, "Crème", "aloe_vera"),
        )
        val recipe = RecipeBuilder.build(routine, Answers(Zone.FACE, SkinType.DRY, Goal.GLOW, Moment.EVENING))
        assertEquals("Evening radiance for dry skin", recipe.title)
        assertEquals(listOf("Aloe vera", "Argan"), recipe.ingredients)
        assertEquals(listOf("1. Cleanser: Gel (Cattier)", "2. Serum: Sérum", "3. Face cream: Crème"), recipe.method)
    }

    @Test
    fun `sans ingrédient connu la recette reste lisible`() {
        val recipe = RecipeBuilder.build(listOf(step(Step.SHAMPOO, "Shampoing", "spa")), null)
        assertEquals("Your skincare recipe", recipe.title)
        assertEquals(listOf("Gentle organic botanicals"), recipe.ingredients)
    }
}
