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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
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
    // Launcher nunca fecha com "voltar": sempre retorna à tela inicial.
    BackHandler { if (vm.screen != Screen.Login) vm.screen = Screen.Home }

    AnimatedContent(targetState = vm.screen, transitionSpec = { screenTransition() }, label = "screen") { s ->
        when (s) {
            Screen.Login -> LoginScreen(vm, onPickAccount)
            Screen.Home -> HomeScreen(vm, onVoice)
            Screen.Drawer -> DrawerScreen(vm)
            Screen.Chat -> ChatScreen(vm, onVoice)
            Screen.Settings -> SettingsScreen(vm, onPickAccount)
        }
    }
}

private val springInt = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset(1, 1))
private val springF = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

/** Cada tela entra do seu jeito: apps sobem, o chat cresce da barra, as configurações vêm da direita. */
private fun AnimatedContentTransitionScope<Screen>.screenTransition(): ContentTransform {
    val from = initialState
    val to = targetState
    return when {
        // Tela inicial → apps: a gaveta sobe, a tela inicial afunda um pouco.
        to == Screen.Drawer -> (slideInVertically(springInt) { it / 3 } + fadeIn(tween(220))) togetherWith
            (scaleOut(springF, targetScale = 0.94f) + fadeOut(tween(200)))
        from == Screen.Drawer -> (scaleIn(springF, initialScale = 0.94f) + fadeIn(tween(260))) togetherWith
            (slideOutVertically(tween(260)) { it / 3 } + fadeOut(tween(200)))
        // Chat: cresce a partir da barra "Pergunte à Lume", lá embaixo.
        to == Screen.Chat -> (scaleIn(springF, initialScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeIn(tween(240))) togetherWith
            (scaleOut(tween(240), targetScale = 1.04f) + fadeOut(tween(200)))
        from == Screen.Chat -> (scaleIn(springF, initialScale = 1.04f) + fadeIn(tween(260))) togetherWith
            (scaleOut(tween(240), targetScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeOut(tween(200)))
        // Configurações: entram pela direita.
        to == Screen.Settings -> (slideInHorizontally(springInt) { it / 2 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(260)) { -it / 6 } + fadeOut(tween(200)))
        from == Screen.Settings -> (slideInHorizontally(springInt) { -it / 6 } + fadeIn(tween(260))) togetherWith
            (slideOutHorizontally(tween(260)) { it / 2 } + fadeOut(tween(200)))
        else -> fadeIn(tween(320)) togetherWith fadeOut(tween(240))
    }
}
