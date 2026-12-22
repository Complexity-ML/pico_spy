package com.complexity.auraskin.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.ProductRepository
import com.complexity.auraskin.data.RoutineBuilder
import com.complexity.auraskin.data.RoutineStep
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ADVISOR_PANEL = "advisor"
private const val CARD_PANEL = "card"
private const val MAX_STEPS = 5

private fun labelPanel(index: Int) = "label-$index"

@Composable
fun HomeStage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val galaxy = remember { ProductGalaxy() }
    val ambiance = remember { AmbianceSphere() }
    val advisor = remember { Advisor() }
    var products by remember { mutableStateOf<List<Product>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var routine by remember { mutableStateOf<List<RoutineStep>>(emptyList()) }
    var exploring by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Product?>(null) }

    val advisorSize = panelSize(560.dp, Dp.Unspecified)
    val cardSize = panelSize(380.dp, Dp.Unspecified)
    val labelSize = panelSize(220.dp, Dp.Unspecified)

    DisposableEffect(galaxy) {
        onDispose {
            ambiance.close()
            galaxy.close()
        }
    }

    fun leaveAmbiance() {
        galaxy.clearSelection()
        selected = null
        ambiance.hide(scope)
    }

    // Le conseiller a fini : on compose la routine et on l'affiche dans la pièce.
    LaunchedEffect(advisor.answers, products, exploring) {
        val all = products ?: return@LaunchedEffect
        val answers = advisor.answers
        selected = null
        ambiance.hide(scope)
        routine = if (answers != null) RoutineBuilder.build(all, answers) else emptyList()
        when {
            exploring -> galaxy.showAll()
            routine.isNotEmpty() -> galaxy.showRoutine(routine.map { it.product })
            else -> galaxy.hideAll()
        }
    }

    SpatialView(
        modifier = Modifier.pointerInput(context, galaxy) {
            detectSpatialTapGesture(
                context,
                targetedToEntity = TargetEntity.any { galaxy.productFor(it) != null },
            ) { tap ->
                galaxy.select(tap.targetEntity)?.let { product ->
                    selected = product
                    ambiance.show(product.ambiance, scope)
                }
            }
        },
        attachments = {
            AttachmentPanel(
                id = ADVISOR_PANEL,
                size = advisorSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER,
            ) {
                Panel {
                    Text("Aura Skin", style = PicoTheme.typography.titleLarge)
                    val question = advisor.question
                    when {
                        loadError != null -> Text(loadError!!, style = PicoTheme.typography.bodyMedium)
                        products == null -> Text("Préparation du studio…", style = PicoTheme.typography.bodyMedium)
                        question != null -> {
                            Text(question.text, style = PicoTheme.typography.bodyLarge)
                            question.choices.forEachIndexed { i, label ->
                                Button(onClick = { advisor.choose(i) }, modifier = Modifier.fillMaxWidth()) {
                                    Text(label)
                                }
                            }
                        }
                        else -> RoutineSummary(
                            routine = routine,
                            exploring = exploring,
                            onToggleExplore = { exploring = !exploring },
                            onRestart = { exploring = false; advisor.restart() },
                        )
                    }
                }
            }
            AttachmentPanel(
                id = CARD_PANEL,
                size = cardSize,
                alignment = AttachmentPanelComponent.Alignment.BOTTOM_CENTER,
            ) {
                selected?.let { product ->
                    ProductCard(product, routine.firstOrNull { it.product == product }, onClose = ::leaveAmbiance)
                }
            }
            repeat(MAX_STEPS) { i ->
                AttachmentPanel(
                    id = labelPanel(i),
                    size = labelSize,
                    alignment = AttachmentPanelComponent.Alignment.BOTTOM_CENTER,
                ) {
                    routine.getOrNull(i)?.let { StepLabel(i, it) }
                }
            }
        },
        initial = { content, attachments ->
            val root = Entity()
            galaxy.root = root
            content.addEntity(root)
            ambiance.attach(root)

            attachments.entity(ADVISOR_PANEL)?.let { panel ->
                panel.components[TransformComponent::class.java]
                    ?.setPosition(Vector3(0f, GalaxyLayout.PANEL_HEIGHT, -1.25f))
                root.addChild(panel)
            }
            attachments.entity(CARD_PANEL)?.let { panel ->
                panel.enabled = false
                galaxy.card = panel
                root.addChild(panel)
            }
            galaxy.labels = (0 until MAX_STEPS).mapNotNull { i ->
                attachments.entity(labelPanel(i))?.also { label ->
                    label.enabled = false
                    root.addChild(label)
                }
            }

            galaxy.loading = scope.launch {
                try {
                    val loaded = withContext(Dispatchers.IO) { ProductRepository.load(context) }
                    galaxy.build(loaded)
                    products = loaded
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    loadError = "Impossible de charger les produits : ${failure.message}"
                }
            }
        },
    )
}

@Composable
private fun RoutineSummary(
    routine: List<RoutineStep>,
    exploring: Boolean,
    onToggleExplore: () -> Unit,
    onRestart: () -> Unit,
) {
    if (routine.isEmpty()) {
        Text("Je n'ai pas trouvé de produit pour ces réponses.", style = PicoTheme.typography.bodyLarge)
    } else {
        Text("Ta routine est autour de toi", style = PicoTheme.typography.titleMedium)
        Text(
            "${routine.size} étapes, de gauche à droite. Touche un produit pour ouvrir sa fiche.",
            style = PicoTheme.typography.bodyMedium,
        )
    }
    Button(onClick = onToggleExplore, modifier = Modifier.fillMaxWidth()) {
        Text(if (exploring) "Revenir à ma routine" else "Explorer tous les soins")
    }
    Button(onClick = onRestart, modifier = Modifier.fillMaxWidth()) { Text("Recommencer") }
}

@Composable
private fun StepLabel(index: Int, step: RoutineStep) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text("${index + 1} · ${step.step.label}", style = PicoTheme.typography.titleSmall)
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun ProductCard(product: Product, routineStep: RoutineStep?, onClose: () -> Unit) {
    Panel {
        routineStep?.let { Text(it.step.label.uppercase(), style = PicoTheme.typography.bodySmall) }
        Text(product.name, style = PicoTheme.typography.titleMedium)
        Text("${product.brand} · ${product.family.label}", style = PicoTheme.typography.bodyMedium)
        routineStep?.let { Text(it.reason, style = PicoTheme.typography.bodyMedium) }
        val badges = buildList {
            if (product.certified) add("Bio certifié")
            if (product.vegan) add("Vegan")
        }
        if (badges.isNotEmpty()) {
            Text(badges.joinToString(" · "), style = PicoTheme.typography.bodyMedium)
        }
        Text("Ingrédients", style = PicoTheme.typography.titleSmall)
        Text(product.ingredients.take(8).joinToString(", "), style = PicoTheme.typography.bodySmall)
        Text("Source : Open Beauty Facts (ODbL)", style = PicoTheme.typography.bodySmall)
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Revenir dans la pièce") }
    }
}
