package com.complexity.auraskin.content

import com.complexity.auraskin.data.Family
import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.Step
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

    /** Ce qu'on peut toucher : une étoile (exploration) ou un flacon 3D (routine), par entité racine. */
    private class Pickable(val entity: Entity, val product: Product, var restScale: Float) {
        val transform: TransformComponent? get() = entity.components[TransformComponent::class.java]
    }

    private val stars = HashMap<String, Pickable>()
    private val starPositions = HashMap<String, Vector3>()
    private val pickables = HashMap<Long, Pickable>()
    private val containers = mutableListOf<Pickable>()
    private var selected: Pickable? = null

    /** Remonte de l'entité touchée (souvent un maillage enfant du flacon) jusqu'à sa racine. */
    private fun pickableFor(entity: Entity?): Pickable? {
        var candidate = entity
        while (candidate != null) {
            pickables[candidate.id]?.let { return it }
            candidate = candidate.getParent()
        }
        return null
    }

    fun productFor(entity: Entity?): Product? = pickableFor(entity)?.product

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
                val star = Pickable(entity, product, 1f)
                stars[product.id] = star
                starPositions[product.id] = center + GalaxyLayout.fibonacciPoint(i, members.size) * radius
                pickables[entity.id] = star
            }
        }
    }

    /**
     * Mode routine : un vrai contenant 3D par produit (flacon, pot, tube…), en deux ailes
     * autour du panneau. Les modèles sont chargés à la demande depuis assets/models.
     */
    suspend fun showRoutine(products: List<Product>) {
        val root = root ?: return
        clearSelection()
        clearContainers()
        stars.values.forEach { it.entity.enabled = false }
        labels.forEach { it.enabled = false }
        products.forEachIndexed { i, product ->
            val model = Entity.loadSuspend(Containers.assetFor(product))
            if (this.root == null) {
                model.destroy(true)
                return
            }
            val base = GalaxyLayout.routinePosition(i, products.size)
            model.components[TransformComponent::class.java]?.apply {
                setPosition(base + Vector3(0f, -Containers.HEIGHT_OFFSET, 0f))
                setScaleVector(uniform(Containers.SCALE))
            }
            model.createCollisionShapes(true)
            model.enableHits()
            root.addChild(model)
            val container = Pickable(model, product, Containers.SCALE)
            containers += container
            pickables[model.id] = container
            labels.getOrNull(i)?.let { label ->
                label.components[TransformComponent::class.java]?.setPosition(GalaxyLayout.labelPosition(base))
                label.enabled = true
            }
        }
    }

    /** Mode exploration : tous les produits, à leur place dans leur constellation. */
    fun showAll() {
        clearSelection()
        clearContainers()
        labels.forEach { it.enabled = false }
        stars.forEach { (id, star) ->
            star.restScale = 1f
            starPositions[id]?.let { star.transform?.setPosition(it) }
            star.transform?.setScaleVector(uniform(1f))
            star.entity.enabled = true
        }
    }

    fun hideAll() {
        clearSelection()
        clearContainers()
        labels.forEach { it.enabled = false }
        stars.values.forEach { it.entity.enabled = false }
    }

    /** Met le produit en avant et ouvre sa fiche au-dessus du panneau. */
    fun select(entity: Entity?): Product? {
        val pickable = pickableFor(entity) ?: return null
        clearSelection()
        val transform = pickable.transform ?: return null
        transform.setScaleVector(uniform(pickable.restScale * 1.25f))
        selected = pickable
        card?.let { panel ->
            panel.components[TransformComponent::class.java]?.setPosition(GalaxyLayout.cardPosition(transform.position))
            panel.enabled = true
        }
        return pickable.product
    }

    fun clearSelection() {
        selected?.let { it.transform?.setScaleVector(uniform(it.restScale)) }
        selected = null
        card?.enabled = false
    }

    private fun clearContainers() {
        containers.forEach { container ->
            pickables.remove(container.entity.id)
            container.entity.destroy(true)
        }
        containers.clear()
    }

    fun close() {
        loading?.cancel()
        stars.clear()
        starPositions.clear()
        pickables.clear()
        containers.clear()
        selected = null
        card = null
        labels = emptyList()
        root?.destroy(true)
        root = null
    }
}

/** Contenants 3D générés par tools/make_containers.py (taille réelle, posés sur y = 0). */
internal object Containers {
    const val SCALE = 1.4f
    /** Le centre visuel d'un flacon (~10 cm) tombe sur la position de routine. */
    const val HEIGHT_OFFSET = 0.07f

    fun assetFor(product: Product): String {
        val name = product.name.lowercase()
        val shape = when {
            listOf("savon", "soap", "seife", "sapone", "jabón").any { it in name } -> "soap"
            product.step == Step.SERUM -> "dropper"
            product.step in setOf(Step.FACE_CREAM, Step.MASK, Step.BODY_CARE) -> "jar"
            product.step in setOf(Step.HANDS, Step.LIPS, Step.SUNSCREEN) -> "tube"
            else -> "pump"
        }
        return "asset://models/${shape}_${product.family.key.replace('-', '_')}.usdz"
    }
}

private fun Entity.enableHits() {
    if (components.has(CollisionComponent::class.java)) {
        components.set(InteractableComponent())
        components.set(HoverEffectComponent())
    }
    getChildren().forEach { it.enableHits() }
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
    fun labelPosition(product: Vector3): Vector3 = product + Vector3(0f, 0.12f, 0f)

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
