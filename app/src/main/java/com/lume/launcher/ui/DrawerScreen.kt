package com.lume.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.data.AppEntry
import com.lume.launcher.data.Apps
import java.text.Normalizer

private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

@Composable
fun DrawerScreen(vm: LumeViewModel) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val list = remember(q, vm.apps) {
        val nq = norm(q.trim())
        if (nq.isEmpty()) vm.apps else vm.apps.filter { norm(it.label).contains(nq) }
    }
    fun launch(app: AppEntry) { Apps.launch(ctx, app); vm.screen = Screen.Home }
    fun askLume() { vm.send(q); vm.screen = Screen.Chat }

    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.88f)).systemBarsPadding().imePadding()) {
        TextField(
            value = q, onValueChange = { q = it },
            placeholder = { Text("Buscar apps ou perguntar à Lume") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                when {
                    list.isNotEmpty() && q.isNotBlank() -> launch(list.first())
                    q.isNotBlank() -> askLume()
                }
            }),
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.White.copy(alpha = 0.1f),
                unfocusedContainerColor = Color.White.copy(alpha = 0.1f),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus)
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (q.isNotBlank()) item {
                Row(
                    Modifier.fillMaxWidth().clickable { askLume() }.padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(12.dp).background(Amber, RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(18.dp))
                    Text("Perguntar à Lume: “$q”", color = Amber, fontSize = 16.sp)
                }
            }
            items(list, key = { it.key }) { app -> AppRow(vm, app) { launch(app) } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(vm: LumeViewModel, app: AppEntry, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 24.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(app.icon, null, Modifier.size(38.dp))
            Spacer(Modifier.width(18.dp))
            Text(app.label, fontSize = 18.sp, color = Color.White)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (vm.isFavorite(app)) "Remover da tela inicial" else "Fixar na tela inicial") },
                onClick = { vm.toggleFavorite(app); menu = false }
            )
            DropdownMenuItem(text = { Text("Informações do app") }, onClick = { Apps.openInfo(ctx, app.pkg); menu = false })
            DropdownMenuItem(text = { Text("Desinstalar") }, onClick = { Apps.uninstall(ctx, app.pkg); menu = false })
        }
    }
}
