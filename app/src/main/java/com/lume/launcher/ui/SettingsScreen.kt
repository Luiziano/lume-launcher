package com.lume.launcher.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.BuildConfig
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen

@Composable
fun SettingsScreen(vm: LumeViewModel, onPickAccount: () -> Unit) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(vm.geminiKey) }
    var model by remember { mutableStateOf(vm.geminiModel) }
    var showKey by remember { mutableStateOf(false) }
    val isDefault = remember {
        ctx.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        )?.activityInfo?.packageName == ctx.packageName
    }
    fun open(i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f)).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.screen = Screen.Home }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text("Configurações", fontSize = 20.sp, color = Cream)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {

            if (!isDefault) Section("Tela inicial") {
                Text("A Lume ainda não é a sua tela inicial padrão.", color = Color.White.copy(alpha = 0.7f))
                Button(onClick = { open(Intent(Settings.ACTION_HOME_SETTINGS)) }) { Text("Definir como tela inicial") }
            }

            Section("Conta") {
                Text(vm.account ?: "Usando sem conta", color = Color.White)
                Row {
                    OutlinedButton(onClick = onPickAccount) { Text(if (vm.account == null) "Entrar com Google" else "Trocar conta") }
                    if (vm.account != null) TextButton(onClick = vm::logout) { Text("Sair") }
                }
            }

            Section("Inteligência artificial (Gemini)") {
                OutlinedTextField(
                    value = key, onValueChange = { key = it },
                    label = { Text("Chave da API do Gemini") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Ocultar" else "Ver") } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model, onValueChange = { model = it },
                    label = { Text("Modelo") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row {
                    Button(onClick = { vm.saveAiSettings(key, model) }) { Text("Salvar") }
                    TextButton(onClick = { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }) {
                        Text("Pegar chave grátis")
                    }
                }
            }

            Section("O que a Lume lembra sobre você") {
                if (vm.memories.isEmpty()) Text("Nada ainda. Conte coisas sobre você no chat.", color = Color.White.copy(alpha = 0.6f))
                vm.memories.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("• ${m.text}", color = Color.White, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.deleteMemory(m) }) { Icon(Icons.Default.Close, "Apagar", tint = Color.White.copy(alpha = 0.5f)) }
                    }
                }
            }

            Section("Atualizações") {
                Text("Versão instalada: ${BuildConfig.VERSION_NAME}", color = Color.White)
                Button(onClick = { vm.checkUpdate(manual = true) }, enabled = !vm.checkingUpdate) {
                    Text(if (vm.checkingUpdate) "Verificando…" else "Verificar atualizações")
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(18.dp))
            .background(Panel).padding(16.dp)
    ) {
        Text(title, color = Amber, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        content()
    }
}
