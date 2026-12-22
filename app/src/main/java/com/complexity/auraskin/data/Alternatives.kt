package com.complexity.auraskin.data

/** Critères de tri des alternatives, tous tirés des données Open Beauty Facts. */
enum class Criterion(val label: String) {
    FRAGRANCE_FREE("Fragrance-free"),
    VEGAN("Vegan"),
    CERTIFIED("Certified organic"),
}

/**
 * Trouve les autres produits d'une étape de la routine, filtrés par critère ou par
 * ingrédient principal, et classés avec le même score que la routine.
 */
object Alternatives {

    private val FRAGRANCES = listOf("parfum", "fragrance", "aroma")

    /** Nom affiché de chaque ingrédient principal (clé = ambiance du produit). */
    val INGREDIENT_NAMES = mapOf(
        "aloe_vera" to "Aloe vera", "karite" to "Shea butter", "tournesol" to "Sunflower",
        "olive" to "Olive", "coco" to "Coconut", "jojoba" to "Jojoba", "argan" to "Argan",
        "rose" to "Rose", "amande" to "Almond", "argile" to "Clay", "agrumes" to "Citrus",
        "lavande" to "Lavender", "eucalyptus" to "Eucalyptus",
    )

    fun candidates(products: List<Product>, step: Step): List<Product> = products.filter { it.step == step }

    fun matches(product: Product, criterion: Criterion): Boolean = when (criterion) {
        Criterion.FRAGRANCE_FREE -> product.ingredients.none { ingredient -> FRAGRANCES.any { it in ingredient } }
        Criterion.VEGAN -> product.vegan
        Criterion.CERTIFIED -> product.certified
    }

    /** Ingrédients principaux présents dans [candidates], du plus fréquent au moins fréquent. */
    fun ingredients(candidates: List<Product>, limit: Int = 4): List<String> =
        candidates.map { it.ambiance }
            .filter { it in INGREDIENT_NAMES }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(limit)
            .map { it.key }

    /** Le meilleur d'abord pour ces réponses ; à score égal, les certifiés bio. */
    fun rank(candidates: List<Product>, answers: Answers): List<Product> =
        candidates.sortedWith(
            compareByDescending<Product> { RoutineBuilder.score(it, answers) }
                .thenByDescending { it.certified }
                .thenBy { it.id },
        )
}
