package com.complexity.auraskin.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Un produit bio issu d'Open Beauty Facts (ODbL), préparé par tools/build_products.py. */
data class Product(
    val id: String,
    val name: String,
    val brand: String,
    val family: Family,
    val step: Step,
    /** Panorama de l'ingrédient principal (assets/ambiances/<ambiance>.jpg). */
    val ambiance: String,
    val certified: Boolean,
    val vegan: Boolean,
    val labels: List<String>,
    val ingredients: List<String>,
    val imageUrl: String,
    val sourceUrl: String,
)

enum class Family(val key: String, val label: String) {
    FACE("visage", "Visage"),
    BODY("corps", "Corps"),
    HAIR("cheveux", "Cheveux"),
    BATH("bain-douche", "Bain & douche"),
    SUN("solaire", "Solaire"),
    MAKEUP("maquillage", "Maquillage");

    companion object {
        fun fromKey(key: String): Family? = entries.firstOrNull { it.key == key }
    }
}

/** Étape de routine, calculée par tools/build_products.py. */
enum class Step(val key: String, val label: String) {
    MAKEUP_REMOVER("makeup_remover", "Démaquillant"),
    FACE_CLEANSER("face_cleanser", "Nettoyant visage"),
    SERUM("serum", "Sérum"),
    FACE_CREAM("face_cream", "Crème visage"),
    SUNSCREEN("sunscreen", "Protection solaire"),
    MASK("mask", "Masque"),
    SHOWER("shower", "Gel douche & savon"),
    BODY_CARE("body_care", "Soin du corps"),
    HANDS("hands", "Crème mains"),
    LIPS("lips", "Soin lèvres"),
    SHAMPOO("shampoo", "Shampooing"),
    CONDITIONER("conditioner", "Après-shampooing");

    companion object {
        fun fromKey(key: String): Step? = entries.firstOrNull { it.key == key }
    }
}

object ProductRepository {
    private const val ASSET = "products.jsonl"

    /** Lit le JSONL ligne par ligne ; à appeler hors du thread principal. */
    fun load(context: Context): List<Product> =
        context.assets.open(ASSET).bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() }.mapNotNull { parse(JSONObject(it)) }.toList()
        }

    private fun parse(o: JSONObject): Product? {
        val family = Family.fromKey(o.optString("family")) ?: return null
        val step = Step.fromKey(o.optString("step")) ?: return null
        return Product(
            id = o.getString("id"),
            name = o.getString("name"),
            brand = o.optString("brand"),
            family = family,
            step = step,
            ambiance = o.optString("ambiance", "spa"),
            certified = o.optBoolean("certified"),
            vegan = o.optBoolean("vegan"),
            labels = o.optJSONArray("labels").toStringList(),
            ingredients = o.optJSONArray("ingredients").toStringList(),
            imageUrl = o.optString("image"),
            sourceUrl = o.optString("source"),
        )
    }

    private fun JSONArray?.toStringList(): List<String> =
        if (this == null) emptyList() else List(length()) { getString(it) }
}
