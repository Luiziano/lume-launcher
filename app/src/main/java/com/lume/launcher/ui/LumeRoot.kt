package com.lume.launcher.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen

@Composable
fun LumeRoot(vm: LumeViewModel, onPickAccount: () -> Unit, onVoice: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.toast) {
        vm.toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.toast = null }
    }
    // Celular novo com backup na nuvem: pergunta se quer trazer tudo de volta.
    vm.restoreOffer?.let { b ->
        if (vm.screen != Screen.Login) androidx.compose.material3.AlertDialog(
            onDismissRequest = vm::dismissRestoreOffer,
            title = { androidx.compose.material3.Text("Restaurar seu backup?") },
            text = {
                androidx.compose.material3.Text(
                    "Encontrei um backup na sua conta" + (if (b.device.isNotBlank()) " (${b.device})" else "") +
                        " com ${b.routines} horários da rotina e ${b.chats} chats. Quer trazer tudo para este celular?"
                )
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = vm::restoreFromCloud) { androidx.compose.material3.Text("Restaurar") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = vm::dismissRestoreOffer) { androidx.compose.material3.Text("Agora não") } },
        )
    }
    // Launcher nunca fecha com "voltar": sempre retorna à tela inicial.
    BackHandler { if (vm.screen != Screen.Login) vm.screen = Screen.Home }

    // Início e gaveta são uma tela só (a gaveta acompanha o dedo), então contam como a mesma "página" aqui.
    // A Rotina fica ao lado do início (deslizar para o lado), então também faz parte dessa página.
    val page = if (vm.screen == Screen.Drawer || vm.screen == Screen.Routine) Screen.Home else vm.screen
    AnimatedContent(targetState = page, transitionSpec = { screenTransition() }, label = "screen") { s ->
        when (s) {
            Screen.Login -> LoginScreen(vm, onPickAccount)
            Screen.Home, Screen.Drawer, Screen.Routine -> HomePager(vm, onVoice)
            Screen.Chat -> ChatScreen(vm, onVoice)
            Screen.Settings -> SettingsScreen(vm, onPickAccount)
        }
    }
}

// Molas mais rápidas e sem "quicar": a tela chega logo e para macia.
private val springInt = spring(dampingRatio = 0.92f, stiffness = 700f, visibilityThreshold = IntOffset(1, 1))
private val springF = spring<Float>(dampingRatio = 0.92f, stiffness = 700f)

/** Cada tela entra do seu jeito: apps sobem, o chat cresce da barra, as configurações vêm da direita. */
private fun AnimatedContentTransitionScope<Screen>.screenTransition(): ContentTransform {
    val from = initialState
    val to = targetState
    return when {
        // Chat: cresce a partir da barra "Pergunte à Lume", lá embaixo.
        to == Screen.Chat -> (scaleIn(springF, initialScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeIn(tween(200))) togetherWith
            (scaleOut(tween(200), targetScale = 1.04f) + fadeOut(tween(200)))
        from == Screen.Chat -> (scaleIn(springF, initialScale = 1.04f) + fadeIn(tween(220))) togetherWith
            (scaleOut(tween(200), targetScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeOut(tween(200)))
        // Configurações: entram pela direita.
        to == Screen.Settings -> (slideInHorizontally(springInt) { it / 2 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(200)))
        from == Screen.Settings -> (slideInHorizontally(springInt) { -it / 6 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(220)) { it / 2 } + fadeOut(tween(200)))
        else -> fadeIn(tween(240)) togetherWith fadeOut(tween(200))
    }
}

private val pageSpring = spring<Float>(dampingRatio = 1f, stiffness = 600f)

/**
 * Início ⇄ Rotina, lado a lado: deslize para a esquerda para ver a rotina, para a direita para voltar.
 * Mesmo esquema da gaveta: o dedo leva a tela e a velocidade ao soltar decide.
 */
@Composable
private fun HomePager(vm: LumeViewModel, onVoice: () -> Unit) {
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(if (vm.screen == Screen.Routine) 1f else 0f) }
    var width by remember { mutableFloatStateOf(1000f) }
    var dragging by remember { mutableStateOf(false) }
    var routineReady by remember { mutableStateOf(vm.screen == Screen.Routine) }
    val atHome by remember { derivedStateOf { x.value <= 0.001f } }
    val atRoutine by remember { derivedStateOf { x.value >= 0.999f } }

    LaunchedEffect(vm.screen) {
        val target = if (vm.screen == Screen.Routine) 1f else 0f
        if (target == 1f) routineReady = true
        if (!dragging && x.targetValue != target) x.animateTo(target, pageSpring)
    }

    val ctrl = remember {
        object : DrawerDrag {
            override fun drag(dy: Float) {
                dragging = true
                routineReady = true
                scope.launch { x.snapTo((x.value - dy / width).coerceIn(0f, 1f)) }
            }
            override fun release(velocityY: Float) {
                dragging = false
                val target = when {
                    velocityY < -900f -> 1f
                    velocityY > 900f -> 0f
                    vm.screen == Screen.Routine -> if (x.value < 0.75f) 0f else 1f
                    else -> if (x.value > 0.25f) 1f else 0f
                }
                vm.screen = if (target == 1f) Screen.Routine else Screen.Home
                scope.launch { x.animateTo(target, pageSpring, initialVelocity = -velocityY / width) }
            }
            override val progress get() = x.value
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }) {
        Box(
            Modifier.fillMaxSize()
                .then(if (atRoutine) Modifier.offset { IntOffset(100_000, 0) } else Modifier)
                .graphicsLayer {
                    val v = x.value
                    translationX = -v * width * 0.25f
                    alpha = 1f - v * 0.7f
                }
        ) {
            HomeAndDrawer(vm, onVoice, ctrl)
        }
        if (routineReady) {
            Box(
                Modifier.fillMaxSize()
                    .then(if (atHome) Modifier.offset { IntOffset(100_000, 0) } else Modifier)
                    .graphicsLayer { translationX = (1f - x.value) * width }
            ) {
                RoutineScreen(vm, ctrl)
            }
        }
    }
}

/** Fecha a gaveta mais rápido que o normal ao tocar num app (o app já está abrindo por cima). */
private val drawerSpring = spring<Float>(dampingRatio = 1f, stiffness = 650f)

/**
 * Tela inicial + gaveta de apps com um único progresso (0 = início, 1 = gaveta).
 * O dedo controla o progresso diretamente; ao soltar, a velocidade decide se abre ou fecha.
 */
@Composable
private fun HomeAndDrawer(vm: LumeViewModel, onVoice: () -> Unit, pager: DrawerDrag) {
    val scope = rememberCoroutineScope()
    val p = remember { Animatable(if (vm.screen == Screen.Drawer) 1f else 0f) }
    var travel by remember { mutableFloatStateOf(1000f) } // quantos px de arrasto vão de 0 a 1
    var dragging by remember { mutableStateOf(false) }
    // A gaveta só é montada na primeira vez que aparece e depois fica pronta (abre sem engasgar).
    var drawerReady by remember { mutableStateOf(vm.screen == Screen.Drawer) }
    val hidden by remember { derivedStateOf { p.value <= 0.001f } }
    val full by remember { derivedStateOf { p.value >= 0.999f } }

    // Botões, "voltar", tocar num app ou o botão Home mudam vm.screen: a animação segue.
    LaunchedEffect(vm.screen) {
        val target = if (vm.screen == Screen.Drawer) 1f else 0f
        if (target == 1f) drawerReady = true
        if (!dragging && p.targetValue != target) p.animateTo(target, drawerSpring)
    }

    val ctrl = remember {
        object : DrawerDrag {
            override fun drag(dy: Float) {
                dragging = true
                drawerReady = true
                scope.launch { p.snapTo((p.value - dy / travel).coerceIn(0f, 1f)) }
            }
            override fun release(velocityY: Float) {
                dragging = false
                val target = when {
                    velocityY < -900f -> 1f
                    velocityY > 900f -> 0f
                    // Basta passar de 1/4 do caminho para completar o gesto.
                    vm.screen == Screen.Drawer -> if (p.value < 0.75f) 0f else 1f
                    else -> if (p.value > 0.25f) 1f else 0f
                }
                vm.screen = if (target == 1f) Screen.Drawer else Screen.Home
                scope.launch { p.animateTo(target, drawerSpring, initialVelocity = -velocityY / travel) }
            }
            override val progress get() = p.value
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { travel = it.height * 0.38f }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val v = p.value
            val sc = 1f - 0.06f * v
            scaleX = sc; scaleY = sc
            alpha = (1f - v * 1.4f).coerceIn(0f, 1f)
        }) {
            HomeScreen(vm, onVoice, ctrl, enabled = !full, pager = pager, pagerEnabled = hidden && vm.screen != Screen.Drawer)
        }
        if (drawerReady) {
            Box(
                Modifier.fillMaxSize()
                    // Fechada: tirada da tela para não receber toques nem desenhar.
                    .then(if (hidden) Modifier.offset { IntOffset(0, 100_000) } else Modifier)
                    .graphicsLayer {
                        val v = p.value
                        translationY = (1f - v) * travel * 0.9f
                        alpha = v.coerceIn(0f, 1f)
                    }
            ) {
                DrawerScreen(vm, ctrl)
            }
        }
    }
}

/** Ponte entre os gestos das telas e o progresso da gaveta. */
interface DrawerDrag {
    /** dy em px: positivo = dedo descendo. */
    fun drag(dy: Float)
    /** velocidade em px/s: negativa = dedo subindo. */
    fun release(velocityY: Float)
    val progress: Float
}
