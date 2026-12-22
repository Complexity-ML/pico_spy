package com.complexity.auraskin.content

import android.util.Log
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.AnchorComponent
import com.pico.spatial.core.ecs.AnchorEntity
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.anchor.AnchorTarget
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Transporte l'utilisateur dans l'univers de l'ingrédient principal du produit :
 * une sphère autour de lui, panorama à 360° plaqué à l'intérieur, en fondu sur la pièce.
 * Panoramas : assets/ambiances/<nom>.jpg (voir tools/prepare_ambiances.py).
 * La sphère suit la position de la tête (pas sa rotation) : on ne peut pas sortir du décor
 * en se déplaçant, et il reste immobile quand on tourne la tête.
 * Toutes les opérations sur les entités se font sur le thread principal.
 */
class AmbianceSphere {
    private var entity: Entity? = null
    private var root: Entity? = null
    private var head: Entity? = null
    private var follow: Job? = null
    private var material: UnlitMaterial? = null
    private val textures = HashMap<String, TextureResource>()
    private var fade: Job? = null
    private var opacity = 0f

    var current: String? = null
        private set

    fun attach(root: Entity) {
        val material = UnlitMaterial.create(BlendingMode.FADE).apply {
            setCullingMode(MaterialCullingMode.FRONT) // on regarde l'intérieur de la sphère
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setOpacity(0f)
        }
        val sphere = ModelEntity(MeshResource.createSphere(RADIUS), material)
        sphere.components[TransformComponent::class.java]?.setPosition(Vector3(0f, GalaxyLayout.EYE_HEIGHT, 0f))
        sphere.enabled = false
        root.addChild(sphere)
        // Sonde invisible accrochée à la caméra, pour lire la position de la tête.
        val head = AnchorEntity(AnchorTarget.createCameraTarget())
        head.components[AnchorComponent::class.java]?.trackingMode = AnchorComponent.TrackingMode.CONTINUOUS
        root.addChild(head)
        this.root = root
        this.head = head
        this.entity = sphere
        this.material = material
    }

    /** Fondu vers l'ambiance [name] ; garde l'ambiance actuelle si son panorama manque. */
    fun show(name: String, scope: CoroutineScope) {
        val material = material ?: return
        val texture = textureFor(name) ?: textureFor(FALLBACK) ?: return
        if (current == name && opacity > 0.99f) return
        fade?.cancel()
        fade = scope.launch {
            if (opacity > 0f) animateTo(0f)        // fondu au noir de l'ambiance précédente
            material.setBaseColorTexture(texture)
            startFollowing(scope)
            entity?.enabled = true
            current = name
            animateTo(1f)
        }
    }

    fun hide(scope: CoroutineScope) {
        if (current == null) return
        fade?.cancel()
        fade = scope.launch {
            animateTo(0f)
            entity?.enabled = false
            follow?.cancel()
            current = null
        }
    }

    fun close() {
        fade?.cancel()
        follow?.cancel()
        textures.clear()
        head = null
        root = null
        entity = null
        material = null
        current = null
    }

    /** Recentre la sphère sur la tête à chaque image tant que l'ambiance est visible. */
    private fun startFollowing(scope: CoroutineScope) {
        if (follow?.isActive == true) return
        follow = scope.launch {
            while (isActive) {
                withFrameNanos { }
                val root = root ?: break
                val head = head ?: break
                val position = runCatching { head.convertPositionTo(Vector3(0f, 0f, 0f), root) }.getOrNull()
                if (position != null) {
                    entity?.components?.get(TransformComponent::class.java)?.setPosition(position)
                }
            }
        }
    }

    private fun textureFor(name: String): TextureResource? =
        textures[name] ?: try {
            TextureResource.load("ambiances/$name.jpg", LoadType.FROM_ASSETS).also { textures[name] = it }
        } catch (failure: Exception) {
            Log.w(TAG, "Panorama manquant : $name", failure)
            null
        }

    private suspend fun animateTo(target: Float) {
        val start = opacity
        val steps = (FADE_MS / FRAME_MS).toInt()
        for (i in 1..steps) {
            opacity = start + (target - start) * i / steps
            material?.setOpacity(opacity)
            delay(FRAME_MS)
        }
    }

    private companion object {
        const val TAG = "AuraSkin"
        const val RADIUS = 5f
        const val FALLBACK = "spa"
        const val FADE_MS = 700L
        const val FRAME_MS = 16L
    }
}
