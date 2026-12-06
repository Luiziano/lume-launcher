package com.lume.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel

@Composable
fun LoginScreen(vm: LumeViewModel, onPickAccount: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).systemBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(Amber))
        Spacer(Modifier.height(24.dp))
        Text("Lume", fontSize = 44.sp, fontWeight = FontWeight.Light, color = Cream)
        Text("Seu dia, mais leve.", fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f))
        Spacer(Modifier.height(56.dp))
        Button(onClick = onPickAccount, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Continuar com a conta Google", fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Escolha uma das contas que já estão no celular. Sem digitar e-mail nem senha.",
            fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f)
        )
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = vm::skipLogin) { Text("Usar sem conta", color = Color.White.copy(alpha = 0.7f)) }
    }
}
