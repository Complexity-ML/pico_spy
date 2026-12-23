package com.complexity.auraskin.data

/**
 * La routine servie comme une recette : les ingrédients principaux des produits,
 * puis la méthode, étape par étape. Idée de la communauté PICO (Discord) : la routine
 * comme ingrédients, le résultat comme plat final.
 */
data class Recipe(val title: String, val ingredients: List<String>, val method: List<String>)

object RecipeBuilder {

    fun build(routine: List<RoutineStep>, answers: Answers?): Recipe {
        val title = answers?.let {
            val zone = it.zone.label.lowercase()
            when (it.zone) {
                Zone.FACE -> "${it.moment.label} ${it.goal.label.lowercase()} for ${it.skin.label.lowercase()} skin"
                else -> "${it.goal.label} ${zone} ritual"
            }
        } ?: "Your skincare recipe"
        val ingredients = routine
            .mapNotNull { Alternatives.INGREDIENT_NAMES[it.product.ambiance] }
            .distinct()
            .ifEmpty { listOf("Gentle organic botanicals") }
        val method = routine.mapIndexed { i, step ->
            val brand = step.product.brand.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            "${i + 1}. ${step.step.label}: ${step.product.name}$brand"
        }
        return Recipe(title, ingredients, method)
    }
}
