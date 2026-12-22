package com.complexity.auraskin.content

import com.complexity.auraskin.data.Family
import com.complexity.auraskin.data.Product
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Job

/**
 * Les produits dans la pièce, en deux modes :
 * - routine : seuls les produits recommandés, en arc devant l'utilisateur, dans l'ordre des étapes ;
 * - exploration : tous les produits, une constellation par famille.
 * Repère du Stage : mètres, +Y vers le haut, l'utilisateur regarde vers -Z.
 * Toutes les opérations sur les entités se font sur le thread principal.
 */
class ProductGalaxy {
    var root: Entity? = null
    var card: Entity? = null
    /** Étiquettes « 1 · Démaquillant », une par étape possible, posées au-dessus des produits. */
    var labels: List<Entity> = emptyList()
    var loading: Job? = null

    private val stars = HashMap<String, Star>()
    private val productsByEntity = HashMap<Long, Product>()
    private var selected: Star? = null

    private class Star(val entity: Entity, val product: Product, val clusterPosition: Vector3) {
        val transform: TransformComponent? get() = entity.components[TransformComponent::class.java]
        var restScale = 1f
    }

    fun productFor(entity: Entity?): Product? = entity?.let { productsByEntity[it.id] }

    fun build(products: List<Product>) {
        val root = root ?: return
        // Une géométrie et une forme de collision partagées, un matériau par famille.
        val mesh = MeshResource.createSphere(GalaxyLayout.STAR_RADIUS)
        val shape = ShapeResource.createSphere(GalaxyLayout.STAR_RADIUS * 1.6f)
        val physics = PhysicsMaterialResource()
        val materials = Family.entries.associateWith { family ->
            UnlitMaterial.create().apply { setBaseColor(GalaxyLayout.colorOf(family)) }
        }

        val byFamily = products.groupBy { it.family }
        val families = Family.entries.filter { byFamily.containsKey(it) }
        families.forEachIndexed { familyIndex, family ->
            val members = byFamily.getValue(family)
            val center = GalaxyLayout.clusterCenter(familyIndex, families.size)
            val radius = GalaxyLayout.clusterRadius(members.size)
            members.forEachIndexed { i, product ->
                val entity = ModelEntity(mesh, materials.getValue(family))
                entity.components.set(CollisionComponent(listOf(shape), physics))
                entity.components.set(InteractableComponent())
                entity.components.set(HoverEffectComponent())
                entity.enabled = false
                root.addChild(entity)
                val star = Star(entity, product, center + GalaxyLayout.fibonacciPoint(i, members.size) * radius)
                stars[product.id] = star
                productsByEntity[entity.id] = product
            }
        }
    }

    /** Mode routine : seuls les produits donnés, en arc devant l'utilisateur. */
    fun showRoutine(products: List<Product>) {
        clearSelection()
        stars.values.forEach { it.entity.enabled = false }
        labels.forEach { it.enabled = false }
        products.forEachIndexed { i, product ->
            val star = stars[product.id] ?: return@forEachIndexed
            val position = GalaxyLayout.routinePosition(i, products.size)
            star.restScale = GalaxyLayout.ROUTINE_SCALE
            star.transform?.setPosition(position)
            star.transform?.setScaleVector(uniform(star.restScale))
            star.entity.enabled = true
            labels.getOrNull(i)?.let { label ->
                label.components[TransformComponent::class.java]?.setPosition(GalaxyLayout.labelPosition(position))
                label.enabled = true
            }
        }
    }

    /** Mode exploration : tous les produits, à leur place dans leur constellation. */
    fun showAll() {
        clearSelection()
        labels.forEach { it.enabled = false }
        stars.values.forEach { star ->
            star.restScale = 1f
            star.transform?.setPosition(star.clusterPosition)
            star.transform?.setScaleVector(uniform(1f))
            star.entity.enabled = true
        }
    }

    fun hideAll() {
        clearSelection()
        labels.forEach { it.enabled = false }
        stars.values.forEach { it.entity.enabled = false }
    }

    /** Met le produit en avant et ouvre sa fiche entre lui et l'utilisateur, un peu au-dessus. */
    fun select(entity: Entity?): Product? {
        val product = productFor(entity) ?: return null
        val star = stars[product.id] ?: return null
        clearSelection()
        val transform = star.transform ?: return null
        transform.setScaleVector(uniform(star.restScale * 1.6f))
        selected = star
        card?.let { panel ->
            panel.components[TransformComponent::class.java]?.setPosition(GalaxyLayout.cardPosition(transform.position))
            panel.enabled = true
        }
        return product
    }

    fun clearSelection() {
        selected?.let { it.transform?.setScaleVector(uniform(it.restScale)) }
        selected = null
        card?.enabled = false
    }

    fun close() {
        loading?.cancel()
        stars.clear()
        productsByEntity.clear()
        selected = null
        card = null
        labels = emptyList()
        root?.destroy(true)
        root = null
    }
}

internal object GalaxyLayout {
    const val EYE_HEIGHT = 1.5f
    const val STAR_RADIUS = 0.013f
    const val ROUTINE_SCALE = 3f
    private const val DISTANCE = 1.8f
    private const val ARC_DEGREES = 110f
    const val PANEL_HEIGHT = EYE_HEIGHT - 0.05f
    private const val ROUTINE_DISTANCE = 1.1f
    private const val ROUTINE_INNER_DEGREES = 22f
    private const val ROUTINE_OUTER_DEGREES = 46f
    private const val CARD_DISTANCE = 1.15f

    fun clusterCenter(index: Int, count: Int): Vector3 {
        val y = EYE_HEIGHT + if (index % 2 == 0) 0.12f else -0.12f
        return onArc(index, count, ARC_DEGREES, DISTANCE, y)
    }

    /**
     * Routine en deux ailes de part et d'autre du panneau du conseiller, à sa hauteur,
     * dans l'ordre des étapes de gauche à droite : le panneau reste dégagé au centre.
     */
    fun routinePosition(index: Int, count: Int): Vector3 {
        val left = (count + 1) / 2
        val (wingIndex, wingCount, sign) = if (index < left) Triple(index, left, -1f) else Triple(index - left, count - left, 1f)
        val t = if (wingCount <= 1) 0.5f else wingIndex / (wingCount - 1f)
        // Aile gauche : de l'extérieur vers le panneau ; aile droite : du panneau vers l'extérieur.
        val fromPanel = if (sign < 0) 1f - t else t
        val degrees = sign * (ROUTINE_INNER_DEGREES + fromPanel * (ROUTINE_OUTER_DEGREES - ROUTINE_INNER_DEGREES))
        val angle = Math.toRadians(degrees.toDouble())
        return Vector3((ROUTINE_DISTANCE * sin(angle)).toFloat(), PANEL_HEIGHT, (-ROUTINE_DISTANCE * cos(angle)).toFloat())
    }

    /** Étiquette juste au-dessus du produit agrandi. */
    fun labelPosition(product: Vector3): Vector3 = product + Vector3(0f, STAR_RADIUS * ROUTINE_SCALE + 0.03f, 0f)

    /**
     * Fiche au-dessus du panneau du conseiller, à distance de lecture, tournée vers le produit
     * touché mais ramenée vers le centre du champ pour ne jamais sortir de la vue.
     */
    fun cardPosition(product: Vector3): Vector3 {
        val angle = atan2(product.x, -product.z) * 0.35f
        return Vector3(CARD_DISTANCE * sin(angle), PANEL_HEIGHT + 0.14f, -CARD_DISTANCE * cos(angle))
    }

    private fun onArc(index: Int, count: Int, arcDegrees: Float, distance: Float, y: Float): Vector3 {
        val t = if (count <= 1) 0.5f else index / (count - 1f)
        val angle = Math.toRadians(((t - 0.5f) * arcDegrees).toDouble())
        return Vector3((distance * sin(angle)).toFloat(), y, (-distance * cos(angle)).toFloat())
    }

    /** Le rayon grandit avec la racine cubique du nombre de produits (densité constante). */
    fun clusterRadius(size: Int): Float = 0.07f * Math.cbrt(size.toDouble()).toFloat()

    /** Point de la sphère de Fibonacci, réparti dans le volume (et pas seulement à la surface). */
    fun fibonacciPoint(i: Int, n: Int): Vector3 {
        val golden = PI * (3.0 - sqrt(5.0))
        val y = 1.0 - 2.0 * (i + 0.5) / n
        val theta = golden * i
        val ring = sqrt(1.0 - y * y)
        val depth = Math.cbrt((i + 1.0) / n)
        return Vector3(
            (cos(theta) * ring * depth).toFloat(),
            (y * depth).toFloat(),
            (sin(theta) * ring * depth).toFloat(),
        )
    }

    fun colorOf(family: Family): Color4 = when (family) {
        Family.FACE -> Color4(0.96f, 0.78f, 0.70f, 1f)
        Family.BODY -> Color4(0.85f, 0.90f, 0.72f, 1f)
        Family.HAIR -> Color4(0.80f, 0.70f, 0.92f, 1f)
        Family.BATH -> Color4(0.66f, 0.86f, 0.92f, 1f)
        Family.SUN -> Color4(1.00f, 0.84f, 0.45f, 1f)
        Family.MAKEUP -> Color4(0.95f, 0.55f, 0.65f, 1f)
    }
}

private fun uniform(s: Float) = Vector3(s, s, s)

private operator fun Vector3.plus(o: Vector3) = Vector3(x + o.x, y + o.y, z + o.z)

private operator fun Vector3.minus(o: Vector3) = Vector3(x - o.x, y - o.y, z - o.z)

private operator fun Vector3.times(s: Float) = Vector3(x * s, y * s, z * s)
