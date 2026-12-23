package com.complexity.auraskin.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.complexity.auraskin.data.Alternatives
import com.complexity.auraskin.data.Product
import com.complexity.auraskin.data.ProductRepository
import com.complexity.auraskin.data.Recipe
import com.complexity.auraskin.data.RecipeBuilder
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
    var selected by remember { mutableStateOf<Product?>(null) }
    var guide by remember { mutableStateOf<AlternativesGuide?>(null) }
    var served by remember { mutableStateOf(false) }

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
    LaunchedEffect(advisor.answers, products) {
        val all = products ?: return@LaunchedEffect
        val answers = advisor.answers
        selected = null
        ambiance.hide(scope)
        guide = null
        routine = if (answers != null) RoutineBuilder.build(all, answers) else emptyList()
    }

    // Ce qui est posé dans la pièce : la routine, ou la page d'alternatives choisie avec Aura.
    val browsing = guide?.takeIf { it.results.isNotEmpty() }
    val shown = browsing?.pageItems ?: routine.map { it.product }
    val labelTexts = if (browsing != null) {
        shown.mapIndexed { i, product -> "${browsing.page * AlternativesGuide.PAGE + i + 1} · ${product.brand.ifBlank { product.name }}" }
    } else {
        routine.mapIndexed { i, step -> "${i + 1} · ${step.step.label}" }
    }
    LaunchedEffect(shown) {
        served = false
        selected = null
        ambiance.hide(scope)
        if (shown.isEmpty()) galaxy.hideAll() else galaxy.showRoutine(shown)
    }

    // La routine servie comme une recette : les flacons rejoignent le bol, Aura lit la recette.
    fun serveRoutine() {
        leaveAmbiance()
        served = true
        scope.launch { galaxy.serve() }
    }

    fun backToRoutine() {
        served = false
        scope.launch { galaxy.unserve() }
    }

    fun openAlternatives(stepIndex: Int) {
        val all = products ?: return
        val answers = advisor.answers ?: return
        leaveAmbiance()
        guide = AlternativesGuide(all, stepIndex, routine[stepIndex].step, answers)
    }

    fun useInRoutine(product: Product) {
        val current = guide ?: return
        val answers = advisor.answers ?: return
        routine = routine.toMutableList().also {
            it[current.stepIndex] = RoutineStep(current.step, product, RoutineBuilder.reason(product, answers))
        }
        guide = null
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
                        products == null -> Text("Preparing your studio…", style = PicoTheme.typography.bodyMedium)
                        guide != null -> GuidePanel(
                            guide = guide!!,
                            onPick = { product ->
                                galaxy.select(product)
                                selected = product
                                ambiance.show(product.ambiance, scope)
                            },
                            onBack = { guide = null },
                        )
                        question != null -> {
                            Text(question.text, style = PicoTheme.typography.bodyLarge)
                            question.choices.forEachIndexed { i, label ->
                                Button(onClick = { advisor.choose(i) }, modifier = Modifier.fillMaxWidth()) {
                                    Text(label)
                                }
                            }
                        }
                        served -> RecipePanel(
                            recipe = RecipeBuilder.build(routine, advisor.answers),
                            onBack = ::backToRoutine,
                        )
                        else -> RoutineSummary(
                            routine = routine,
                            onServe = ::serveRoutine,
                            onRestart = { advisor.restart() },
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
                    val answers = advisor.answers
                    val stepIndex = routine.indexOfFirst { it.product == product }
                    val current = guide
                    ProductCard(
                        product = product,
                        stepLabel = current?.step?.label ?: routine.getOrNull(stepIndex)?.step?.label,
                        reason = answers?.let { RoutineBuilder.reason(product, it) },
                        onClose = ::leaveAmbiance,
                    ) {
                        when {
                            current != null && routine.getOrNull(current.stepIndex)?.product != product ->
                                Button(onClick = { useInRoutine(product) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Use in my routine")
                                }
                            current == null && stepIndex >= 0 -> {
                                val count = Alternatives.candidates(products.orEmpty(), routine[stepIndex].step).size
                                if (count > 1) {
                                    Button(onClick = { openAlternatives(stepIndex) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("See alternatives ($count)")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            repeat(MAX_STEPS) { i ->
                AttachmentPanel(
                    id = labelPanel(i),
                    size = labelSize,
                    alignment = AttachmentPanelComponent.Alignment.BOTTOM_CENTER,
                ) {
                    labelTexts.getOrNull(i)?.let { StepLabel(it) }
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
                    products = loaded
                    // Outil de test : adb shell setprop debug.auraskin.ambiance aloe_vera
                    debugProperty("debug.auraskin.ambiance")?.let { name ->
                        kotlinx.coroutines.delay(1500) // après la mise en place de la routine
                        ambiance.show(name, scope)
                    }
                    // Tournage de la vidéo : adb shell setprop debug.auraskin.demo 1
                    // (ou « recipe » : seulement les questions puis la recette)
                    val demo = debugProperty("debug.auraskin.demo")
                    if (demo == "1" || demo == "recipe") {
                        playDemo(
                            recipeOnly = demo == "recipe",
                            serve = ::serveRoutine,
                            backToRoutine = ::backToRoutine,
                            advisor = advisor,
                            routine = { routine },
                            guide = { guide },
                            select = { product ->
                                galaxy.select(product)
                                selected = product
                                ambiance.show(product.ambiance, scope)
                            },
                            leave = ::leaveAmbiance,
                            openAlternatives = ::openAlternatives,
                            useInRoutine = ::useInRoutine,
                            closeGuide = { guide = null },
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    loadError = "Could not load products: ${failure.message}"
                }
            }
        },
    )
}

@Composable
private fun RoutineSummary(
    routine: List<RoutineStep>,
    onServe: () -> Unit,
    onRestart: () -> Unit,
) {
    if (routine.isEmpty()) {
        Text("I couldn't find products for these answers.", style = PicoTheme.typography.bodyLarge)
    } else {
        Text("Your routine is all around you", style = PicoTheme.typography.titleMedium)
        Text(
            "${routine.size} steps, from left to right. Tap a product to see what's inside.",
            style = PicoTheme.typography.bodyMedium,
        )
        Button(onClick = onServe, modifier = Modifier.fillMaxWidth()) { Text("Serve it as a recipe") }
    }
    Button(onClick = onRestart, modifier = Modifier.fillMaxWidth()) { Text("Start over") }
}

@Composable
private fun RecipePanel(recipe: Recipe, onBack: () -> Unit) {
    Text("Your recipe", style = PicoTheme.typography.bodySmall)
    Text(recipe.title, style = PicoTheme.typography.titleMedium)
    Text("Ingredients", style = PicoTheme.typography.titleSmall)
    Text(recipe.ingredients.joinToString("  ·  "), style = PicoTheme.typography.bodyMedium)
    Text("Method", style = PicoTheme.typography.titleSmall)
    recipe.method.forEach { Text(it, style = PicoTheme.typography.bodyMedium) }
    Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back to my routine") }
}

@Composable
private fun GuidePanel(guide: AlternativesGuide, onPick: (Product) -> Unit, onBack: () -> Unit) {
    val question = guide.question
    when {
        question != null -> {
            Text(question.text, style = PicoTheme.typography.bodyLarge)
            question.choices.forEachIndexed { i, label ->
                Button(onClick = { guide.choose(i) }, modifier = Modifier.fillMaxWidth()) { Text(label) }
            }
        }
        guide.listMode -> {
            Text("${guide.filterLabel} · ${guide.results.size} products", style = PicoTheme.typography.titleMedium)
            Column(
                modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                guide.results.forEachIndexed { i, product ->
                    Button(onClick = { onPick(product) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${i + 1}. ${product.name}" + if (product.brand.isNotBlank()) " · ${product.brand}" else "")
                    }
                }
            }
            Button(onClick = { guide.listMode = false }, modifier = Modifier.fillMaxWidth()) { Text("Back to 3D view") }
        }
        else -> {
            val first = guide.page * AlternativesGuide.PAGE + 1
            val last = first + guide.pageItems.size - 1
            Text("${guide.filterLabel}: $first–$last of ${guide.results.size}", style = PicoTheme.typography.titleMedium)
            Text("Tap a product to see what's inside.", style = PicoTheme.typography.bodyMedium)
            if (guide.results.size > AlternativesGuide.PAGE) {
                Button(onClick = guide::nextPage, modifier = Modifier.fillMaxWidth()) {
                    Text(if (guide.hasMore) "Show ${AlternativesGuide.PAGE} more" else "Back to the best ones")
                }
                Button(onClick = { guide.listMode = true }, modifier = Modifier.fillMaxWidth()) { Text("See all as a list") }
            }
        }
    }
    Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back to my routine") }
}

@Composable
private fun StepLabel(text: String) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, style = PicoTheme.typography.titleSmall)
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
private fun ProductCard(
    product: Product,
    stepLabel: String?,
    reason: String?,
    onClose: () -> Unit,
    actions: @Composable () -> Unit,
) {
    Panel {
        stepLabel?.let { Text(it.uppercase(), style = PicoTheme.typography.bodySmall) }
        Text(product.name, style = PicoTheme.typography.titleMedium)
        Text("${product.brand} · ${product.family.label}", style = PicoTheme.typography.bodyMedium)
        reason?.let { Text(it, style = PicoTheme.typography.bodyMedium) }
        val badges = buildList {
            if (product.certified) add("Certified organic")
            if (product.vegan) add("Vegan")
        }
        if (badges.isNotEmpty()) {
            Text(badges.joinToString(" · "), style = PicoTheme.typography.bodyMedium)
        }
        Text("Ingredients", style = PicoTheme.typography.titleSmall)
        Text(product.ingredients.take(8).joinToString(", "), style = PicoTheme.typography.bodySmall)
        Text("Source: Open Beauty Facts (ODbL)", style = PicoTheme.typography.bodySmall)
        actions()
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Back to the room") }
    }
}

/** Propriété système de test (ambiance forcée, démo de tournage) ; null si absente. */
private suspend fun debugProperty(name: String): String? = withContext(Dispatchers.IO) {
    runCatching {
        ProcessBuilder("getprop", name).start()
            .inputStream.bufferedReader().readText().trim()
    }.getOrNull()?.takeIf { it.isNotEmpty() }
}

/**
 * Démo de tournage : rejoue le parcours d'un utilisateur avec les mêmes actions que les boutons,
 * à un rythme régulier (l'émulateur ne permet pas de viser précisément des taps successifs).
 */
private suspend fun playDemo(
    recipeOnly: Boolean,
    serve: () -> Unit,
    backToRoutine: () -> Unit,
    advisor: Advisor,
    routine: () -> List<RoutineStep>,
    guide: () -> AlternativesGuide?,
    select: (Product) -> Unit,
    leave: () -> Unit,
    openAlternatives: (Int) -> Unit,
    useInRoutine: (Product) -> Unit,
    closeGuide: () -> Unit,
) {
    suspend fun pause(seconds: Double) = kotlinx.coroutines.delay((seconds * 1000).toLong())
    fun mark(scene: String) = android.util.Log.i("AuraSkinDemo", "scene=$scene")

    mark("start")
    pause(DEMO_START_S)
    mark("questions")
    // Visage, peau sèche, hydratation, matin, sans préférence de label.
    for (answer in listOf(0, 0, 0, 0, 1)) {
        advisor.choose(answer)
        pause(2.5)
    }
    mark("routine")
    if (recipeOnly) {
        pause(5.0)
        mark("recipe")
        serve()
        pause(10.0)
        mark("end")
        return
    }
    pause(11.0) // la routine apparaît ; le temps de la parcourir du regard

    val steps = routine()
    val cream = steps.indexOfFirst { it.step.label == "Face cream" }.takeIf { it >= 0 } ?: (steps.size - 1)
    val serum = steps.indexOfFirst { it.step.label == "Serum" }.takeIf { it >= 0 } ?: 0
    mark("cream")
    select(steps[cream].product)
    pause(7.0)
    leave()
    pause(2.0)
    mark("serum")
    select(steps[serum].product)
    pause(7.0)
    leave()
    pause(2.0)

    // Alternatives guidées pour la crème : un ingrédient précis.
    mark("alternatives")
    select(routine()[cream].product)
    pause(3.0)
    openAlternatives(cream)
    pause(3.5)
    val criteria = guide()?.question?.choices.orEmpty()
    guide()?.choose(criteria.indexOfFirst { it.startsWith("A specific ingredient") }.coerceAtLeast(0))
    pause(3.0)
    mark("ingredient")
    guide()?.choose(0)
    pause(6.0)
    mark("list")
    guide()?.listMode = true
    pause(4.0)
    val pick = guide()?.results?.firstOrNull { it != routine()[cream].product } ?: return
    mark("pick")
    select(pick)
    pause(6.0)
    mark("use")
    useInRoutine(pick)
    pause(1.0)
    closeGuide()
    pause(5.0)
    mark("final")
    select(routine()[cream].product)
    pause(5.0)
    leave()
    pause(2.0)
    mark("recipe")
    serve()
    pause(10.0)
    backToRoutine()
    pause(3.0)
    mark("end")
}

private const val DEMO_START_S = 4.0
