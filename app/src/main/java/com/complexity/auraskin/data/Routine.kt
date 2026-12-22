package com.complexity.auraskin.data

/** Réponses du chatbot. */
enum class Zone(val label: String) { FACE("Visage"), BODY("Corps"), HAIR("Cheveux") }

enum class SkinType(val label: String) { DRY("Sèche"), OILY("Grasse"), COMBINATION("Mixte"), SENSITIVE("Sensible") }

enum class Goal(val label: String) { HYDRATE("Hydratation"), GLOW("Éclat"), SOOTHE("Apaisement"), PURIFY("Purifier") }

enum class Moment(val label: String) { MORNING("Matin"), EVENING("Soir") }

data class Answers(
    val zone: Zone,
    val skin: SkinType,
    val goal: Goal,
    val moment: Moment = Moment.MORNING,
    val certifiedOnly: Boolean = false,
)

data class RoutineStep(val step: Step, val product: Product, val reason: String)

/**
 * Compose une routine sans IA : un produit par étape, choisi par mots-clés dans les ingrédients
 * et le nom. Déterministe : mêmes réponses, même routine.
 */
object RoutineBuilder {

    fun stepsFor(answers: Answers): List<Step> = when (answers.zone) {
        Zone.FACE -> when (answers.moment) {
            Moment.MORNING -> listOf(Step.FACE_CLEANSER, Step.SERUM, Step.FACE_CREAM, Step.SUNSCREEN)
            Moment.EVENING -> listOf(Step.MAKEUP_REMOVER, Step.FACE_CLEANSER, Step.SERUM, Step.FACE_CREAM, Step.MASK)
        }
        Zone.BODY -> listOf(Step.SHOWER, Step.BODY_CARE, Step.HANDS, Step.LIPS)
        Zone.HAIR -> listOf(Step.SHAMPOO, Step.CONDITIONER)
    }

    fun build(products: List<Product>, answers: Answers): List<RoutineStep> =
        stepsFor(answers).mapNotNull { step ->
            val candidates = products.filter { it.step == step }
            val pool = if (answers.certifiedOnly) candidates.filter { it.certified }.ifEmpty { candidates } else candidates
            pool.maxWithOrNull(compareBy<Product> { score(it, answers) }.thenBy { it.certified }.thenByDescending { it.id })
                ?.let { RoutineStep(step, it, reason(it, answers)) }
        }

    internal fun score(product: Product, answers: Answers): Int {
        val text = (product.ingredients + product.name.lowercase()).joinToString(" ")
        var score = 0
        score += 3 * SKIN_KEYWORDS.getValue(answers.skin).count { it in text }
        score += 3 * GOAL_KEYWORDS.getValue(answers.goal).count { it in text }
        if (answers.skin == SkinType.SENSITIVE) score -= 4 * IRRITANTS.count { it in text }
        if (product.certified) score += 2
        return score
    }

    private fun reason(product: Product, answers: Answers): String {
        val text = (product.ingredients + product.name.lowercase()).joinToString(" ")
        val hits = (GOAL_KEYWORDS.getValue(answers.goal) + SKIN_KEYWORDS.getValue(answers.skin))
            .filter { it in text }
            .mapNotNull { KEYWORD_NAMES[it] }
            .distinct()
            .take(2)
        return if (hits.isEmpty()) "Formule bio adaptée à cette étape"
        else "Contient ${hits.joinToString(" et ")}"
    }

    private val SKIN_KEYWORDS = mapOf(
        SkinType.DRY to listOf("butyrospermum", "karité", "shea", "squalane", "glycerin", "hyaluron", "avocado", "persea"),
        SkinType.OILY to listOf("clay", "argile", "kaolin", "zinc", "melaleuca", "tea tree", "salicyl", "hamamelis"),
        SkinType.COMBINATION to listOf("aloe", "hyaluron", "jojoba", "simmondsia", "niacinamide"),
        SkinType.SENSITIVE to listOf("calendula", "aloe", "avena", "avoine", "bisabolol", "allantoin", "chamomilla"),
    )

    private val GOAL_KEYWORDS = mapOf(
        Goal.HYDRATE to listOf("hyaluron", "aloe", "glycerin", "squalane", "hydrat"),
        Goal.GLOW to listOf("ascorb", "vitamin c", "citrus", "rosa", "rose", "éclat", "glow"),
        Goal.SOOTHE to listOf("calendula", "chamomilla", "camomille", "centella", "bisabolol", "avena", "apais"),
        Goal.PURIFY to listOf("clay", "argile", "zinc", "salicyl", "melaleuca", "charcoal", "charbon", "purif"),
    )

    private val IRRITANTS = listOf("parfum", "fragrance", "limonene", "linalool", "alcohol denat", "menthol")

    private val KEYWORD_NAMES = mapOf(
        "butyrospermum" to "du karité", "karité" to "du karité", "shea" to "du karité",
        "squalane" to "du squalane", "glycerin" to "de la glycérine", "hyaluron" to "de l'acide hyaluronique",
        "avocado" to "de l'huile d'avocat", "persea" to "de l'huile d'avocat",
        "clay" to "de l'argile", "argile" to "de l'argile", "kaolin" to "de l'argile", "zinc" to "du zinc",
        "melaleuca" to "du tea tree", "tea tree" to "du tea tree", "salicyl" to "de l'acide salicylique",
        "hamamelis" to "de l'hamamélis", "aloe" to "de l'aloe vera", "jojoba" to "du jojoba",
        "simmondsia" to "du jojoba", "niacinamide" to "de la niacinamide", "calendula" to "du calendula",
        "avena" to "de l'avoine", "avoine" to "de l'avoine", "bisabolol" to "du bisabolol",
        "allantoin" to "de l'allantoïne", "chamomilla" to "de la camomille", "camomille" to "de la camomille",
        "ascorb" to "de la vitamine C", "vitamin c" to "de la vitamine C", "citrus" to "des agrumes",
        "rosa" to "de la rose", "rose" to "de la rose", "centella" to "de la centella",
        "charcoal" to "du charbon", "charbon" to "du charbon",
    )
}
