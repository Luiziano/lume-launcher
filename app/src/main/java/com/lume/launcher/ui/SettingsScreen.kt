package com.lume.launcher.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.BuildConfig
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.agent.Wallpapers
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size

@Composable
fun SettingsScreen(vm: LumeViewModel, onPickAccount: () -> Unit) {
    LaunchedEffect(Unit) { if (vm.showSettingsHint) vm.dismissSettingsHint() }
    val ctx = LocalContext.current
    val isDefault = remember {
        ctx.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        )?.activityInfo?.packageName == ctx.packageName
    }
    fun open(i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    Column(Modifier.fillMaxSize().background(C.screen).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.screen = Screen.Home }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text("Configurações", fontSize = 20.sp, color = C.text)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {

            if (!isDefault) Section("Tela inicial") {
                Text("A Lume ainda não é a sua tela inicial padrão.", color = C.text.copy(alpha = 0.7f))
                Button(onClick = { open(Intent(Settings.ACTION_HOME_SETTINGS)) }) { Text("Definir como tela inicial") }
            }

            Section("Conta e nuvem") {
                Text(vm.account ?: "Usando sem conta", color = C.text)
                Text(
                    when {
                        vm.cloudOn -> "☁️ Nuvem ligada: a memória da Lume fica salva na sua conta e vai com você para outro celular."
                        vm.cloudAvailable -> "Entre com Google para ligar a nuvem (o cérebro da Lume)."
                        else -> "Memória salva só neste celular."
                    },
                    color = C.text.copy(alpha = 0.6f), fontSize = 13.sp
                )
                Row {
                    OutlinedButton(onClick = onPickAccount, enabled = !vm.signingIn) {
                        Text(when { vm.signingIn -> "Entrando…"; vm.account == null || (vm.cloudAvailable && !vm.cloudOn) -> "Entrar com Google"; else -> "Trocar conta" })
                    }
                    if (vm.account != null) TextButton(onClick = vm::logout) { Text("Sair") }
                }
            }

            Section("Papel de parede") {
                Text("Toque num tema. Você também pode pedir no chat: “coloca o papel de parede oceano na tela de bloqueio”.",
                    color = C.text.copy(alpha = 0.6f), fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                WallpaperPicker(vm)
            }

            Section("Inteligência artificial") {
                Text(
                    if (vm.aiReady) "✓ IA Gemini já incluída na Lume. Nada para configurar."
                    else "A IA não está ativada nesta versão. Verifique se há atualização.",
                    color = if (vm.aiReady) C.text else Amber
                )
            }

            Section("O que a Lume lembra sobre você") {
                if (vm.memories.isEmpty()) Text("Nada ainda. Conte coisas sobre você no chat.", color = C.text.copy(alpha = 0.6f))
                vm.memories.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("• ${m.text}", color = C.text, modifier = Modifier.weight(1f))
                        if (m.kind != "geral") Text(m.kind, color = C.text.copy(alpha = 0.4f), fontSize = 12.sp)
                        IconButton(onClick = { vm.deleteMemory(m) }) { Icon(Icons.Default.Close, "Apagar", tint = C.text.copy(alpha = 0.5f)) }
                    }
                }
            }

            Section("Atualizações") {
                Text("Versão instalada: ${BuildConfig.VERSION_NAME}", color = C.text)
                Button(onClick = { vm.checkUpdate(manual = true) }, enabled = !vm.checkingUpdate) {
                    Text(if (vm.checkingUpdate) "Verificando…" else "Verificar atualizações")
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun WallpaperPicker(vm: LumeViewModel) {
    var chosen by remember { mutableStateOf<Wallpapers.Theme?>(null) }
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        items(Wallpapers.all.size) { i ->
            val t = Wallpapers.all[i]
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(width = 64.dp, height = 112.dp).clip(RoundedCornerShape(14.dp))
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(t.top), Color(t.bottom), Color(t.glow).copy(alpha = 0.8f))))
                        .then(if (chosen == t) Modifier.border(2.dp, Amber, RoundedCornerShape(14.dp)) else Modifier)
                        .clickable { chosen = t }
                )
                Text(t.name, color = C.text, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    chosen?.let { t ->
        Spacer(Modifier.height(8.dp))
        Row {
            TextButton(onClick = { vm.applyWallpaper(t, home = true, lock = true); chosen = null }) { Text("As duas telas") }
            TextButton(onClick = { vm.applyWallpaper(t, home = true, lock = false); chosen = null }) { Text("Início") }
            TextButton(onClick = { vm.applyWallpaper(t, home = false, lock = true); chosen = null }) { Text("Bloqueio") }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(18.dp))
            .background(C.card).padding(16.dp)
    ) {
        Text(title, color = C.accentText, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        content()
    }
}
