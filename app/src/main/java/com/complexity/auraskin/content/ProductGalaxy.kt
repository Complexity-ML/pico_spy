package com.complexity.auraskin.content

import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.Step
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

/**
 * Les produits recommandés dans la pièce : un contenant 3D par étape, en arc devant
 * l'utilisateur, dans l'ordre de la routine.
 * Repère du Stage : mètres, +Y vers le haut, l'utilisateur regarde vers -Z.
 * Toutes les opérations sur les entités se font sur le thread principal.
 */
class ProductGalaxy {
    var root: Entity? = null
    var card: Entity? = null
    /** Étiquettes « 1 · Démaquillant », une par étape possible, posées au-dessus des produits. */
    var labels: List<Entity> = emptyList()
    var loading: Job? = null

    /** Ce qu'on peut toucher : un flacon 3D, par entité racine. */
    private class Pickable(val entity: Entity, val product: Product, var restScale: Float, val home: Vector3) {
        val transform: TransformComponent? get() = entity.components[TransformComponent::class.java]
    }

    private val pickables = HashMap<Long, Pickable>()
    private val containers = mutableListOf<Pickable>()
    private var selected: Pickable? = null
    /** Le bol de la recette, au centre, quand la routine est « servie ». */
    private var bowl: Entity? = null

    var served = false
        private set

    /** Remonte de l'entité touchée (souvent un maillage enfant du flacon) jusqu'à sa racine. */
    private fun pickableFor(entity: Entity?): Pickable? {
        var candidate = entity
        while (candidate != null) {
            pickables[candidate.id]?.let { return it }
            candidate = candidate.getParent()
        }
        return null
    }

    /** Produit touché ; aucun pendant la recette, où les flacons ne sont plus cliquables. */
    fun productFor(entity: Entity?): Product? = if (served) null else pickableFor(entity)?.product

    /**
     * Mode routine : un vrai contenant 3D par produit (flacon, pot, tube…), en deux ailes
     * autour du panneau. Les modèles sont chargés à la demande depuis assets/models.
     */
    suspend fun showRoutine(products: List<Product>) {
        val root = root ?: return
        clearSelection()
        clearContainers()
        labels.forEach { it.enabled = false }
        products.forEachIndexed { i, product ->
            val model = Entity.loadSuspend(Containers.assetFor(product))
            if (this.root == null) {
                model.destroy(true)
                return
            }
            val base = GalaxyLayout.routinePosition(i, products.size)
            val home = base + Vector3(0f, -Containers.HEIGHT_OFFSET, 0f)
            model.components[TransformComponent::class.java]?.apply {
                setPosition(home)
                setScaleVector(uniform(Containers.SCALE))
            }
            model.createCollisionShapes(true)
            model.enableHits()
            root.addChild(model)
            val container = Pickable(model, product, Containers.SCALE, home)
            containers += container
            pickables[model.id] = container
            labels.getOrNull(i)?.let { label ->
                label.components[TransformComponent::class.java]?.setPosition(GalaxyLayout.labelPosition(base))
                label.enabled = true
            }
        }
    }

    fun hideAll() {
        clearSelection()
        clearContainers()
        labels.forEach { it.enabled = false }
    }

    /**
     * Sert la routine comme une recette : les flacons quittent leurs ailes et se rassemblent
     * en cercle autour d'un bol, à droite du panneau du conseiller.
     */
    suspend fun serve() {
        val root = root ?: return
        if (served || containers.isEmpty()) return
        served = true
        clearSelection()
        labels.forEach { it.enabled = false }
        val bowl = bowl ?: createBowl().also { root.addChild(it); bowl = it }
        bowl.enabled = true
        val count = containers.size
        animate(
            containers.mapIndexed { i, c -> c to GalaxyLayout.bowlSlot(i, count) },
            toScale = Containers.SERVED_SCALE,
            bowlFrom = 0f, bowlTo = 1f,
        )
    }

    /** Remet chaque flacon à sa place dans la routine. */
    suspend fun unserve() {
        if (!served) return
        served = false
        clearSelection()
        animate(containers.map { it to it.home }, toScale = Containers.SCALE, bowlFrom = 1f, bowlTo = 0f)
        bowl?.enabled = false
        labels.take(containers.size).forEach { it.enabled = true }
    }

    private suspend fun animate(targets: List<Pair<Pickable, Vector3>>, toScale: Float, bowlFrom: Float, bowlTo: Float) {
        val starts = targets.map { (c, _) -> c.transform?.position ?: c.home }
        val fromScale = targets.firstOrNull()?.first?.restScale ?: toScale
        val steps = (SERVE_MS / FRAME_MS).toInt()
        for (step in 1..steps) {
            val t = step / steps.toFloat()
            val e = t * t * (3 - 2 * t) // smoothstep
            targets.forEachIndexed { i, (c, target) ->
                c.transform?.apply {
                    setPosition(lerp(starts[i], target, e))
                    setScaleVector(uniform(fromScale + (toScale - fromScale) * e))
                }
            }
            val b = bowlFrom + (bowlTo - bowlFrom) * e
            bowl?.components?.get(TransformComponent::class.java)?.setScaleVector(Vector3(b, b * BOWL_SQUASH, b))
            delay(FRAME_MS)
        }
        targets.forEach { (c, _) -> c.restScale = toScale }
    }

    private fun createBowl(): Entity {
        val material = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.96f, 0.90f, 0.80f, 1f)) // crème
            setRoughness(0.35f)
            setMetallic(0f)
        }
        return ModelEntity(MeshResource.createSphere(BOWL_RADIUS), material).apply {
            components[TransformComponent::class.java]?.apply {
                setPosition(GalaxyLayout.BOWL_CENTER)
                setScaleVector(Vector3(0f, 0f, 0f))
            }
        }
    }

    /** Met le produit en avant et ouvre sa fiche au-dessus du panneau. */
    fun select(entity: Entity?): Product? {
        if (served) return null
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

    /**
     * Sélection depuis la liste : le flacon s'il est dans la pièce, sinon la fiche seule,
     * devant l'utilisateur.
     */
    fun select(product: Product) {
        containers.firstOrNull { it.product == product }?.let {
            select(it.entity)
            return
        }
        clearSelection()
        card?.let { panel ->
            panel.components[TransformComponent::class.java]
                ?.setPosition(GalaxyLayout.cardPosition(Vector3(0f, GalaxyLayout.PANEL_HEIGHT, -1f)))
            panel.enabled = true
        }
    }

    fun clearSelection() {
        selected?.let { it.transform?.setScaleVector(uniform(it.restScale)) }
        selected = null
        card?.enabled = false
    }

    private fun clearContainers() {
        served = false
        bowl?.enabled = false
        containers.forEach { container ->
            pickables.remove(container.entity.id)
            container.entity.destroy(true)
        }
        containers.clear()
    }

    fun close() {
        loading?.cancel()
        pickables.clear()
        containers.clear()
        selected = null
        card = null
        labels = emptyList()
        bowl = null
        root?.destroy(true)
        root = null
    }
}

/** Contenants 3D générés par tools/make_containers.py (taille réelle, posés sur y = 0). */
internal object Containers {
    const val SCALE = 1.4f
    /** Plus petits autour du bol, pour que le cercle reste lisible. */
    const val SERVED_SCALE = 1.0f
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
    const val PANEL_HEIGHT = EYE_HEIGHT - 0.05f
    private const val ROUTINE_DISTANCE = 1.1f
    private const val ROUTINE_INNER_DEGREES = 20f
    private const val ROUTINE_OUTER_DEGREES = 40f
    private const val CARD_DISTANCE = 1.15f

    /**
     * Routine en deux ailes de part et d'autre du panneau du conseiller, à sa hauteur,
     * dans l'ordre des étapes de gauche à droite : le panneau reste dégagé au centre.
     */
    fun routinePosition(index: Int, count: Int): Vector3 {
        val left = (count + 1) / 2
        val (wingIndex, wingCount, sign) = if (index < left) Triple(index, left, -1f) else Triple(index - left, count - left, 1f)
        val t = if (wingCount <= 1) 0f else wingIndex / (wingCount - 1f)
        // Aile gauche : de l'extérieur vers le panneau ; aile droite : du panneau vers l'extérieur.
        val fromPanel = if (sign < 0 && wingCount > 1) 1f - t else t
        val degrees = sign * (ROUTINE_INNER_DEGREES + fromPanel * (ROUTINE_OUTER_DEGREES - ROUTINE_INNER_DEGREES))
        val angle = Math.toRadians(degrees.toDouble())
        return Vector3((ROUTINE_DISTANCE * sin(angle)).toFloat(), PANEL_HEIGHT, (-ROUTINE_DISTANCE * cos(angle)).toFloat())
    }

    /** Centre du bol de la recette : à droite du panneau, à hauteur de regard. */
    val BOWL_CENTER = Vector3(0.62f, PANEL_HEIGHT - 0.02f, -1.2f)
    private const val BOWL_RING = 0.17f

    /** Place d'un flacon dans le cercle autour du bol, en commençant par la gauche. */
    fun bowlSlot(index: Int, count: Int): Vector3 {
        val a = Math.PI + 2 * Math.PI * index / count
        return Vector3(
            BOWL_CENTER.x + (BOWL_RING * cos(a)).toFloat(),
            BOWL_CENTER.y - 0.03f,
            BOWL_CENTER.z + (BOWL_RING * sin(a)).toFloat() * 0.6f,
        )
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

}

private fun uniform(s: Float) = Vector3(s, s, s)

private operator fun Vector3.plus(o: Vector3) = Vector3(x + o.x, y + o.y, z + o.z)

private fun lerp(a: Vector3, b: Vector3, t: Float) = Vector3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)

private const val SERVE_MS = 1100L
private const val FRAME_MS = 16L
private const val BOWL_RADIUS = 0.09f
private const val BOWL_SQUASH = 0.45f
