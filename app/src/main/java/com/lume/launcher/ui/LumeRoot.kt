package com.lume.launcher.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
fun LumeRoot(vm: LumeViewModel, onPickAccount: () -> Unit, onVoice: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.toast) {
        vm.toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.toast = null }
    }
    // Launcher nunca fecha com "voltar": sempre retorna à tela inicial.
    BackHandler { if (vm.screen != Screen.Login) vm.screen = Screen.Home }

    AnimatedContent(targetState = vm.screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
        when (s) {
            Screen.Login -> LoginScreen(vm, onPickAccount)
            Screen.Home -> HomePager(vm, onVoice)
            Screen.Drawer -> DrawerScreen(vm)
            Screen.Chat -> ChatScreen(vm, onVoice)
            Screen.Settings -> SettingsScreen(vm, onPickAccount)
        }
    }
}

/** Tela inicial com páginas: deslize para o lado para abrir a música. */
@androidx.compose.runtime.Composable
private fun HomePager(vm: LumeViewModel, onVoice: () -> Unit) {
    val pager = androidx.compose.foundation.pager.rememberPagerState(pageCount = { 2 })
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    BackHandler(enabled = pager.currentPage != 0) { scope.launch { pager.animateScrollToPage(0) } }
    LaunchedEffect(vm.homeTick) { if (pager.currentPage != 0) pager.animateScrollToPage(0) }
    // Fora da aba de música o player pausa (ele precisa estar visível para tocar).
    LaunchedEffect(pager.settledPage) { if (pager.settledPage != 1) vm.music.pause() }
    // A aba de música é sempre escura: ícones da barra de status brancos nela.
    val view = androidx.compose.ui.platform.LocalView.current
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    LaunchedEffect(pager.currentPage, dark) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars =
            pager.currentPage == 0 && !dark
    }
    androidx.compose.foundation.layout.Box {
        androidx.compose.foundation.pager.HorizontalPager(state = pager, beyondViewportPageCount = 1) { page ->
            if (page == 0) HomeScreen(vm, onVoice) else MusicScreen(vm.music)
        }
        // Pontinhos indicando as páginas (início / música).
        if (pager.currentPage == 0) androidx.compose.foundation.layout.Row(
            androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 22.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)
        ) {
            val onWall = rememberOnWallpaper()
            repeat(2) { i ->
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.size(6.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (i == pager.currentPage) onWall else onWall.copy(alpha = 0.4f))
                )
            }
        }
    }
}
