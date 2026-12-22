package com.complexity.auraskin.content

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.complexity.auraskin.data.Answers
import com.complexity.auraskin.data.Goal
import com.complexity.auraskin.data.Moment
import com.complexity.auraskin.data.SkinType
import com.complexity.auraskin.data.Zone

/** Une question du conseiller et ses réponses possibles. */
data class Question(val text: String, val choices: List<String>)

/** Conseiller scripté : enchaîne les questions et produit les réponses du questionnaire. */
class Advisor {
    private var zone: Zone? = null
    private var skin: SkinType? = null
    private var goal: Goal? = null
    private var moment: Moment? = null

    var question by mutableStateOf<Question?>(firstQuestion())
        private set
    var answers by mutableStateOf<Answers?>(null)
        private set

    fun choose(index: Int) {
        when {
            zone == null -> zone = Zone.entries[index]
            skin == null -> skin = SkinType.entries[index]
            goal == null -> goal = Goal.entries[index]
            zone == Zone.FACE && moment == null -> moment = Moment.entries[index]
            else -> answers = Answers(zone!!, skin!!, goal!!, moment ?: Moment.MORNING, certifiedOnly = index == 0)
        }
        question = if (answers == null) nextQuestion() else null
    }

    fun restart() {
        zone = null; skin = null; goal = null; moment = null
        answers = null
        question = firstQuestion()
    }

    private fun firstQuestion() = Question(
        "Bonjour, je suis ton conseiller Aura. On prend soin de quoi aujourd'hui ?",
        Zone.entries.map { it.label },
    )

    private fun nextQuestion(): Question = when {
        skin == null -> Question(
            if (zone == Zone.HAIR) "Comment est ton cuir chevelu ?" else "Comment décrirais-tu ta peau ?",
            SkinType.entries.map { it.label },
        )
        goal == null -> Question("Quelle est ta priorité ?", Goal.entries.map { it.label })
        zone == Zone.FACE && moment == null -> Question("Routine du matin ou du soir ?", Moment.entries.map { it.label })
        else -> Question(
            "Uniquement des produits bio certifiés (Ecocert, Cosmos…) ?",
            listOf("Oui, certifiés", "Peu importe"),
        )
    }
}
