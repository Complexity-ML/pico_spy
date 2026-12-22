package com.complexity.auraskin.content

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.complexity.auraskin.data.Alternatives
import com.complexity.auraskin.data.Answers
import com.complexity.auraskin.data.Criterion
import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.Step

/**
 * Aura guide la recherche d'une alternative pour une étape de la routine : une question
 * de tri (critère ou ingrédient), puis les meilleurs produits par pages de [PAGE].
 */
class AlternativesGuide(
    products: List<Product>,
    val stepIndex: Int,
    val step: Step,
    private val answers: Answers,
) {
    private val candidates = Alternatives.candidates(products, step)
    val total = candidates.size

    /** Une réponse possible : son texte et ce qu'elle fait. */
    private class Choice(val label: String, val action: () -> Unit)

    private var choices: List<Choice> = emptyList()

    var question by mutableStateOf<Question?>(null)
        private set
    var results by mutableStateOf<List<Product>>(emptyList())
        private set
    var filterLabel by mutableStateOf("")
        private set
    var page by mutableStateOf(0)
        private set
    var listMode by mutableStateOf(false)

    val pageItems: List<Product> get() = results.drop(page * PAGE).take(PAGE)
    val hasMore: Boolean get() = (page + 1) * PAGE < results.size

    init {
        askCriterion()
    }

    fun choose(index: Int) {
        choices.getOrNull(index)?.action?.invoke()
    }

    fun nextPage() {
        page = if (hasMore) page + 1 else 0
    }

    private fun ask(text: String, options: List<Choice>) {
        choices = options
        question = Question(text, options.map { it.label })
    }

    private fun askCriterion() {
        val options = buildList {
            add(Choice("Best match for me (${candidates.size})") { show("Best match", candidates) })
            Criterion.entries.forEach { criterion ->
                val matching = candidates.filter { Alternatives.matches(it, criterion) }
                if (matching.isNotEmpty() && matching.size < candidates.size) {
                    add(Choice("${criterion.label} (${matching.size})") { show(criterion.label, matching) })
                }
            }
            if (Alternatives.ingredients(candidates).isNotEmpty()) {
                add(Choice("A specific ingredient") { askIngredient() })
            }
        }
        ask("What matters most in your ${step.label.lowercase()}?", options)
    }

    private fun askIngredient() {
        val options = Alternatives.ingredients(candidates).map { key ->
            val matching = candidates.filter { it.ambiance == key }
            val name = Alternatives.INGREDIENT_NAMES.getValue(key)
            Choice("$name (${matching.size})") { show(name, matching) }
        }
        ask("Which ingredient would you like?", options)
    }

    private fun show(label: String, matching: List<Product>) {
        filterLabel = label
        results = Alternatives.rank(matching, answers)
        page = 0
        question = null
    }

    companion object {
        const val PAGE = 5
    }
}
