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
            Screen.Home -> HomeScreen(vm, onVoice)
            Screen.Drawer -> DrawerScreen(vm)
            Screen.Chat -> ChatScreen(vm, onVoice)
            Screen.Settings -> SettingsScreen(vm, onPickAccount)
        }
    }
}
