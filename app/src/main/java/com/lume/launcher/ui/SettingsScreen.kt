package com.lume.launcher.ui

import android.content.Intent
import androidx.compose.material.icons.filled.Lock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.BuildConfig
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.UpdateState
import com.lume.launcher.data.Usage

/** Páginas das configurações, como no app Ajustes do celular. */
private enum class Page(val title: String) {
    Main("Configurações"), Account("Conta e nuvem"), Wallpapers("Papel de parede"), HomeScreen("Tela inicial"), AppList("Lista de apps"),
    Ai("Inteligência artificial"), Memory("Memória da Lume"), Voice("Lume por voz"), ScreenTime("Tempo de tela"),
    Backup("Backup"), Cleanup("Limpeza"), Updates("Atualizações"), About("Sobre a Lume"), Permissions("Permissões"), AllowedApps("Privacidade e aprendizado"),
}

@Composable
fun SettingsScreen(vm: LumeViewModel, onPickAccount: () -> Unit) {
    LaunchedEffect(Unit) { if (vm.showSettingsHint) vm.dismissSettingsHint() }
    var page by rememberSaveable { mutableStateOf(Page.Main) }
    LaunchedEffect(vm.settingsPageRequest) {
        when (vm.settingsPageRequest) { "limpeza" -> page = Page.Cleanup; "backup" -> page = Page.Backup; "voz" -> page = Page.Voice; "permissoes" -> page = Page.Permissions; "apps_liberados" -> page = Page.AllowedApps; "lista_apps" -> page = Page.AppList; "ia" -> page = Page.Ai }
        vm.settingsPageRequest = null
    }
    BackHandler(enabled = page != Page.Main) { page = Page.Main }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val spec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1))
            if (targetState != Page.Main)
                (slideInHorizontally(spec) { it } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(tween(260)) { -it / 4 } + fadeOut(tween(200)))
            else
                (slideInHorizontally(spec) { -it / 4 } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200)))
        },
        label = "settings"
    ) { p ->
        Column(Modifier.fillMaxSize().background(C.screen).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (p == Page.Main) vm.screen = Screen.Home else page = Page.Main }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                }
                if (p != Page.Main) Text(p.title, fontSize = 19.sp, color = C.text, fontWeight = FontWeight.Medium)
            }
            when (p) {
                Page.Main -> MainPage(vm) { page = it }
                Page.Account -> Scroll { AccountPage(vm, onPickAccount) }
                Page.Wallpapers -> WallpaperLibraryScreen(vm)
                Page.HomeScreen -> Scroll { HomePage(vm) }
                Page.AppList -> Scroll { AppListPage(vm) }
                Page.Ai -> Scroll { AiPage(vm) }
                Page.Memory -> Scroll { MemoryPage(vm) }
                Page.ScreenTime -> Scroll { ScreenTimePage(vm) }
                Page.Voice -> Scroll { VoicePage(vm) }
                Page.Backup -> Scroll { BackupPage(vm, onPickAccount) }
                Page.Cleanup -> Scroll { CleanupPage(vm) }
                Page.Updates -> Scroll { UpdatesPage(vm) }
                Page.About -> Scroll { AboutPage() }
                Page.Permissions -> Scroll { PermissionsPage() }
                Page.AllowedApps -> Scroll { AllowedAppsPage(vm) }
            }
        }
    }
}

@Composable
private fun Scroll(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), content = {
        content(); Spacer(Modifier.height(32.dp))
    })
}

// ---------------- Página principal ----------------

@Composable
private fun MainPage(vm: LumeViewModel, go: (Page) -> Unit) {
    val ctx = LocalContext.current
    val isDefault = remember { isDefaultLauncher(ctx) }
    LaunchedEffect(Unit) { vm.loadCleanup() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Text("Configurações", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = C.text, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp))

        // Cartão do perfil.
        val name = vm.firstName ?: "Você"
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(C.card).clickable { go(Page.Account) }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(Amber), contentAlignment = Alignment.Center) {
                Text(name.take(1).uppercase(), color = Color(0xFF1A1300), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(name, color = C.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(vm.account ?: "Entre com Google", color = C.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (vm.cloudOn) "☁️ Nuvem ligada" else "Nuvem desligada", color = if (vm.cloudOn) Success else C.muted, fontSize = 12.sp)
            }
            Chevron()
        }

        if (!isDefault) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Amber.copy(alpha = 0.16f))
                    .clickable { open(ctx, Intent(Settings.ACTION_HOME_SETTINGS)) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("A Lume ainda não é a sua tela inicial. Toque para definir.", color = C.text, modifier = Modifier.weight(1f))
                Chevron()
            }
        }

        Group("Personalização") {
            Item(IconImage, Color(0xFF8E5CF7), "Papel de parede", "Biblioteca de papéis de parede") { go(Page.Wallpapers) }
            Item(IconGrid, Color(0xFF10B981), "Lista de apps", vm.drawerLook.style.title) { go(Page.AppList) }
            Item(Icons.Default.Home, Color(0xFF2F80ED), "Tela inicial", if (isDefault) "A Lume é a sua tela inicial" else "Não é a tela padrão") { go(Page.HomeScreen) }
        }
        Group("Lume") {
            Item(IconSparkles, Amber, "Inteligência artificial", if (vm.aiReady) "Ativada" else "Desativada") { go(Page.Ai) }
            Item(IconBulb, Color(0xFFFF4F8B), "Memória da Lume", "${vm.memories.size} coisas sobre você") { go(Page.Memory) }
            Item(MicIcon, Color(0xFFEF6C2F), "Lume por voz", "Chamar a Lume em qualquer tela") { go(Page.Voice) }
            val missing = remember { permissionList(ctx).count { !it.ok() } }
            val learned = remember { com.lume.launcher.agent.Learner.summary(ctx).size }
            Item(IconSparkles, Color(0xFF6366F1), "Privacidade e aprendizado", if (com.lume.launcher.data.Prefs(ctx).learning) "Aprendendo com $learned app${if (learned == 1) "" else "s"} · banco e galeria nunca" else "Aprendizado desligado") { go(Page.AllowedApps) }
            Item(Icons.Default.Lock, Color(0xFF22A06B), "Permissões", if (missing == 0) "Tudo liberado" else "$missing para liberar", badge = missing > 0) { go(Page.Permissions) }
        }
        Group("Sistema") {
            Item(IconTimer, Success, "Tempo de tela", vm.usage?.let { "Hoje: " + Usage.format(it.today) } ?: "Ver uso do celular") { go(Page.ScreenTime) }
            Item(IconCloud, Color(0xFF0EA5E9), "Backup", backupSubtitle(vm)) { go(Page.Backup) }
            Item(
                IconBroom, Color(0xFFF59E0B), "Limpeza",
                vm.unusedApps?.let { if (it.isEmpty()) "Nenhum app parado" else "${it.size} app${if (it.size > 1) "s" else ""} sem uso há 30 dias" } ?: "Apps que você não usa",
                badge = (vm.unusedApps?.size ?: 0) >= 3
            ) { go(Page.Cleanup) }
            Item(
                Icons.Default.Refresh, Color(0xFF6B7280), "Atualizações",
                if (vm.update is UpdateState.Available) "Nova versão disponível" else "Versão ${BuildConfig.VERSION_NAME}",
                badge = vm.update is UpdateState.Available
            ) { go(Page.Updates) }
            Item(Icons.Default.Info, Color(0xFF14B8A6), "Sobre a Lume", null) { go(Page.About) }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title.uppercase(), color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 6.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.card), content = content)
}

@Composable
private fun Item(icon: ImageVector, color: Color, title: String, subtitle: String?, badge: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = C.text, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge) Box(Modifier.size(10.dp).clip(CircleShape).background(Warn))
        Chevron()
    }
}

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = C.muted)

@Composable
private fun Card(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(C.card).padding(16.dp)) {
        if (title != null) { Text(title, color = C.accentText, fontWeight = FontWeight.Medium); Spacer(Modifier.height(8.dp)) }
        content()
    }
}

@Composable
private fun AppListPage(vm: LumeViewModel) {
    val look = vm.drawerLook
    fun set(l: com.lume.launcher.data.DrawerLook) = vm.updateDrawerLook(l)
    val style = look.style
    val listLike = style == com.lume.launcher.data.DrawerStyle.LIST || style == com.lume.launcher.data.DrawerStyle.CARDS || style == com.lume.launcher.data.DrawerStyle.DETAILED

    Card("Estilo") {
        com.lume.launcher.data.DrawerStyle.entries.forEach { st ->
            val sel = st == style
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (sel) Amber.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { set(look.copy(style = st)) }.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.RadioButton(selected = sel, onClick = { set(look.copy(style = st)) })
                Column(Modifier.weight(1f).padding(start = 6.dp)) {
                    Text(st.title + if (st == com.lume.launcher.data.DrawerStyle.LIST) "  · padrão" else "", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(st.desc, color = C.muted, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Note("Para ver, volte para a tela inicial e deslize para cima.")
    }

    Card("Ícones e nomes") {
        Choice("Tamanho dos ícones", listOf(0 to "Pequeno", 1 to "Médio", 2 to "Grande"), look.iconSize) { set(look.copy(iconSize = it)) }
        Choice("Espaçamento", listOf(0 to "Compacto", 1 to "Normal", 2 to "Arejado"), look.spacing) { set(look.copy(spacing = it)) }
        if (style == com.lume.launcher.data.DrawerStyle.GRID)
            Choice("Colunas", listOf(3 to "3", 4 to "4", 5 to "5"), look.columns) { set(look.copy(columns = it)) }
        if (style == com.lume.launcher.data.DrawerStyle.GRID)
            Toggle("Abas de categoria no topo", look.tabs) { set(look.copy(tabs = it)) }
        if (listLike) {
            Toggle("Mostrar ícones na lista", look.listIcons) { set(look.copy(listIcons = it)) }
            if (style == com.lume.launcher.data.DrawerStyle.LIST) Toggle("Lista em cartões (estilo iPhone)", look.listCards) { set(look.copy(listCards = it)) }
            if (look.group == "letra") Toggle("Letras do lado em curva", look.curve) { set(look.copy(curve = it)) }
        } else if (style == com.lume.launcher.data.DrawerStyle.GRID || style == com.lume.launcher.data.DrawerStyle.FLOW || style == com.lume.launcher.data.DrawerStyle.START || style == com.lume.launcher.data.DrawerStyle.CATEGORIES)
            Toggle("Mostrar nomes dos apps", look.showNames) { set(look.copy(showNames = it)) }
    }

    Card("Organização") {
        Choice("Ordem", listOf("az" to "A–Z", "uso" to "Mais usados"), look.sort) { set(look.copy(sort = it)) }
        if (listLike)
            Choice("Agrupar", listOf("nenhum" to "Nenhum", "letra" to "Por letra", "categoria" to "Categoria"), look.group) { set(look.copy(group = it)) }
        else if (style == com.lume.launcher.data.DrawerStyle.GRID || style == com.lume.launcher.data.DrawerStyle.BLOCKS)
            Choice("Agrupar", listOf("nenhum" to "Nenhum", "categoria" to "Categoria"), if (look.group == "categoria") "categoria" else "nenhum") { set(look.copy(group = it)) }
        else Note(when (style) {
            com.lume.launcher.data.DrawerStyle.FLOW -> "O Essential Flow já agrupa por categoria e mostra os recentes no topo."
            com.lume.launcher.data.DrawerStyle.START -> "No Menu Iniciar, os fixados são os seus favoritos da tela inicial (ou os mais abertos)."
            com.lume.launcher.data.DrawerStyle.CATEGORIES -> "Os apps já ficam separados por categoria."
            else -> "As pastas já agrupam os apps por categoria."
        })
        if (style == com.lume.launcher.data.DrawerStyle.CARDS && vm.usage == null) { Spacer(Modifier.height(6.dp)); Note("Para mostrar o tempo de uso ao lado de cada app, libere “Acesso ao uso” em Configurações › Tempo de tela.") }
        if (look.sort == "uso") { Spacer(Modifier.height(6.dp)); Note("“Mais usados” aprende com os apps que você abre pela Lume.") }
    }

    Card("Aparência") {
        Choice("Tema da lista", listOf("auto" to "Automático", "claro" to "Claro", "escuro" to "Escuro"), look.theme) { set(look.copy(theme = it)) }
        Note("Automático segue o modo claro/escuro do celular.")
    }

    Spacer(Modifier.height(4.dp))
    OutlinedButton(onClick = { set(com.lume.launcher.data.DrawerLook()) }, modifier = Modifier.fillMaxWidth()) { Text("Voltar ao padrão") }
    Spacer(Modifier.height(24.dp))
}

/** Escolha em botões lado a lado (segmentado). */
@Composable
private fun <T> Choice(label: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Text(label, color = C.text, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.text.copy(alpha = 0.07f)).padding(3.dp)) {
        options.forEach { (id, t) ->
            val sel = id == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (sel) Amber else Color.Transparent)
                    .clickable { onPick(id) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) { Text(t, color = if (sel) Color(0xFF1A1300) else C.text, fontSize = 13.sp, maxLines = 1, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal) }
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = C.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun Note(text: String) = Text(text, color = C.muted, fontSize = 13.sp, lineHeight = 18.sp)

// ---------------- Subpáginas ----------------

@Composable
private fun AccountPage(vm: LumeViewModel, onPickAccount: () -> Unit) {
    Card("Conta") {
        Text(vm.account ?: "Usando sem conta", color = C.text, fontSize = 16.sp)
        Spacer(Modifier.height(4.dp))
        Note(
            when {
                vm.cloudOn -> "☁️ Nuvem ligada: a memória da Lume fica salva na sua conta Google e vai com você para outro celular."
                vm.cloudAvailable -> "Entre com Google para ligar a nuvem, o cérebro da Lume."
                else -> "A memória fica salva só neste celular."
            }
        )
        Spacer(Modifier.height(10.dp))
        Row {
            Button(onClick = onPickAccount, enabled = !vm.signingIn) {
                Text(when { vm.signingIn -> "Entrando…"; vm.account == null || (vm.cloudAvailable && !vm.cloudOn) -> "Entrar com Google"; else -> "Trocar conta" })
            }
            if (vm.account != null) TextButton(onClick = vm::logout) { Text("Sair") }
        }
    }
}

@Composable
private fun HomePage(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val isDefault = remember { isDefaultLauncher(ctx) }
    Card("Montar a tela inicial") {
        Text("Escolha widgets (relógio, bateria, Wi-Fi, sinal…), arraste para onde quiser e mude o visual.", color = C.text)
        Spacer(Modifier.height(10.dp))
        Button(onClick = { vm.editingHome = true; vm.screen = Screen.Home }) { Text("Personalizar tela inicial") }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().clickable { vm.updateHome(vm.homeLayout.copy(hideStatusBar = !vm.homeLayout.hideStatusBar)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Esconder a barra de cima", color = C.text)
                Text("Hora, bateria e notificações somem do topo", color = C.muted, fontSize = 12.sp)
            }
            Switch(vm.homeLayout.hideStatusBar, { v -> vm.updateHome(vm.homeLayout.copy(hideStatusBar = v)) })
        }
    }
    Card("Tela inicial padrão") {
        Text(if (isDefault) "✓ A Lume é a sua tela inicial." else "A Lume ainda não é a sua tela inicial padrão.", color = C.text)
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { open(ctx, Intent(Settings.ACTION_HOME_SETTINGS)) }) { Text(if (isDefault) "Trocar tela inicial" else "Definir como tela inicial") }
    }
    Card("Gestos") {
        Gesture("Deslizar para cima", "Abre os apps")
        Gesture("Tocar duas vezes", "Abre estas configurações")
        Gesture("Segurar num espaço vazio", "Monta a tela inicial: widgets e posições")
        Gesture("Tocar em “Pergunte à Lume”", "Começa um chat novo")
        Gesture("Segurar um app", "Informações ou desinstalar")
    }
}

@Composable
private fun Gesture(what: String, does: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(what, color = C.text, modifier = Modifier.weight(1f))
        Text(does, color = C.muted, fontSize = 13.sp)
    }
}

@Composable
private fun AiPage(vm: LumeViewModel) {
    AiProvidersSection()
    Card("O que você pode pedir") {
        listOf(
            "“Me acorda amanhã às 6h30”", "“Timer de 10 minutos”", "“Abre o WhatsApp”", "“Liga a lanterna”",
            "“Coloca um papel de parede cristão na tela de bloqueio”", "“Marca dentista sexta às 14h”", "“Lembra que meu aniversário é 12 de março”",
        ).forEach { Text("• $it", color = C.text, modifier = Modifier.padding(vertical = 3.dp)) }
    }
    Card("Chats") { Note("Cada assunto vira um chat separado. Você pode voltar nele ou apagar quando quiser, pelo botão ☰ dentro do chat.") }
}

/** Várias IAs em fila: a Lume usa a primeira disponível e pula para a próxima quando a cota acaba. */
@Composable
private fun AiProvidersSection() {
    val ctx = LocalContext.current
    val prefs = remember { com.lume.launcher.data.Prefs(ctx) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    val list = remember(tick) { com.lume.launcher.ai.Brain.statuses(ctx) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(15_000); tick++ } }
    val now = System.currentTimeMillis()
    val active = list.firstOrNull { it.hasKey && it.blockedUntil <= now && com.lume.launcher.ai.Brain.isOn(ctx, it.provider) }

    Card("Fila de IAs") {
        Note("A Lume usa a primeira da lista. Quando a cota grátis dela acaba (ou ela cai), passa sozinha para a próxima, e volta para a melhor assim que a cota renova. Use ↑ ↓ para mudar a ordem.")
        Spacer(Modifier.height(6.dp))
        Text(active?.let { "Em uso agora: ${it.provider.name} (${it.provider.company})" } ?: "⚠️ Nenhuma IA disponível agora",
            color = if (active != null) Success else Amber, fontWeight = FontWeight.Medium)
    }
    list.forEachIndexed { i, st ->
        val p = st.provider
        var expanded by remember(p.id) { mutableStateOf(false) }
        var result by remember(p.id) { mutableStateOf<String?>(null) }
        var on by remember(p.id, tick) { mutableStateOf(com.lume.launcher.ai.Brain.isOn(ctx, p)) }
        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(20.dp)).background(C.card).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = C.accentText, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                Column(Modifier.weight(1f).clickable { expanded = !expanded }) {
                    Text("${p.name} · ${p.company}", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    val state = when {
                        !st.hasKey -> "Sem chave — toque para configurar"
                        !on -> "Desligada"
                        st.blockedUntil > now -> (st.reason ?: "Pausada") + " · volta às " + java.time.Instant.ofEpochMilli(st.blockedUntil).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0).toString().take(5)
                        else -> "✓ Pronta" + if (st.usesToday > 0) " · ${st.usesToday} uso${if (st.usesToday > 1) "s" else ""} hoje" else ""
                    }
                    Text(state, color = if (st.hasKey && on && st.blockedUntil <= now) Success else C.muted, fontSize = 12.sp)
                }
                IconButton(onClick = {
                    val ids = list.map { it.provider.id }.toMutableList()
                    if (i > 0) { java.util.Collections.swap(ids, i, i - 1); com.lume.launcher.ai.Brain.setOrder(ctx, ids); tick++ }
                }) { Text("↑", color = if (i > 0) C.text else C.muted, fontSize = 20.sp) }
                IconButton(onClick = {
                    val ids = list.map { it.provider.id }.toMutableList()
                    if (i < ids.size - 1) { java.util.Collections.swap(ids, i, i + 1); com.lume.launcher.ai.Brain.setOrder(ctx, ids); tick++ }
                }) { Text("↓", color = if (i < list.size - 1) C.text else C.muted, fontSize = 20.sp) }
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                Note(p.note)
                Spacer(Modifier.height(8.dp))
                if (p.keyName != "gemini" && com.lume.launcher.ai.Brain.embedded(p)) {
                    Note("✓ Já funciona sem colar nada: a chave fica protegida no servidor da Lume, fora do APK. Só preencha abaixo se quiser usar a sua.")
                    Spacer(Modifier.height(4.dp))
                }
                when (p.keyName) {
                    "gemini" -> Note(if (com.lume.launcher.ai.Endpoints.hasProxy) "✓ Já funciona sem colar nada (chave protegida no servidor da Lume, fora do APK)." else "Sem chave do Gemini nesta versão: cole a sua em Configurações › IA.")
                    "custom" -> {
                        KeyField("Endereço (ex.: https://api.exemplo.com/v1)", prefs.customAiUrl, secret = false) { prefs.customAiUrl = it; tick++ }
                        KeyField("Chave", prefs.customAiKey) { prefs.customAiKey = it; tick++ }
                        KeyField("Modelo", prefs.customAiModel, secret = false) { prefs.customAiModel = it; tick++ }
                    }
                    "groq" -> KeyField("Chave da Groq (gsk_…)", prefs.groqKey) { prefs.groqKey = it; com.lume.launcher.ai.Brain.resetBlocks(ctx); tick++ }
                    "openrouter" -> KeyField("Chave do OpenRouter (sk-or-…)", prefs.openrouterKey) { prefs.openrouterKey = it; com.lume.launcher.ai.Brain.resetBlocks(ctx); tick++ }
                    "nvidia" -> KeyField("Chave da NVIDIA (nvapi-…)", prefs.aiKey("nvidia")) { prefs.setAiKey("nvidia", it); com.lume.launcher.ai.Brain.resetBlocks(ctx); tick++ }
                    "mistral" -> KeyField("Chave da Mistral", prefs.aiKey("mistral")) { prefs.setAiKey("mistral", it); com.lume.launcher.ai.Brain.resetBlocks(ctx); tick++ }
                    "cohere" -> KeyField("Chave da Cohere", prefs.aiKey("cohere")) { prefs.setAiKey("cohere", it); com.lume.launcher.ai.Brain.resetBlocks(ctx); tick++ }
                    "cloudflare" -> {
                        KeyField("ID da conta Cloudflare", prefs.aiKey("cloudflare_account"), secret = false) { prefs.setAiKey("cloudflare_account", it); tick++ }
                        KeyField("Token da API (Workers AI)", prefs.aiKey("cloudflare")) { prefs.setAiKey("cloudflare", it); com.lume.launcher.ai.Brain.resetBlocks(ctx); tick++ }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (p.signup.isNotBlank() && p.keyName != "gemini") OutlinedButton(onClick = { open(ctx, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(p.signup))) }) { Text("Pegar chave grátis") }
                    OutlinedButton(enabled = st.hasKey, onClick = { result = "Testando…"; scope.launch { result = com.lume.launcher.ai.Brain.test(ctx, p); tick++ } }) { Text("Testar") }
                    androidx.compose.material3.Switch(checked = on, onCheckedChange = { on = it; com.lume.launcher.ai.Brain.setOn(ctx, p, it); tick++ })
                }
                result?.let { Spacer(Modifier.height(6.dp)); Text(it, color = if (it.startsWith("✓")) Success else C.muted, fontSize = 13.sp) }
            }
        }
    }
}

@Composable
private fun KeyField(label: String, value: String, secret: Boolean = true, onSave: (String) -> Unit) {
    var text by remember(label) { mutableStateOf(value) }
    androidx.compose.material3.OutlinedTextField(
        value = text, onValueChange = { text = it; onSave(it) }, label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
    )
}

@Composable
private fun MemoryPage(vm: LumeViewModel) {
    Note(if (vm.cloudOn) "Guardado na nuvem, na sua conta Google." else "Guardado só neste celular. Entre com Google para levar para a nuvem.")
    Spacer(Modifier.height(6.dp))
    if (vm.memories.isEmpty()) Card { Note("Nada ainda. Conte coisas sobre você no chat e a Lume vai aprendendo.") }
    vm.memories.groupBy { it.kind }.forEach { (kind, list) ->
        Card(kind.replaceFirstChar { it.uppercase() }) {
            list.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(color = C.text.copy(alpha = 0.06f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.text, color = C.text, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
                    IconButton(onClick = { vm.deleteMemory(m) }) { Icon(Icons.Default.Close, "Apagar", tint = C.text.copy(alpha = 0.45f)) }
                }
            }
        }
    }
}

@Composable
private fun ScreenTimePage(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val s = vm.usage
    if (!vm.hasUsageAccess || s == null) Card("Permissão") {
        Note("Permita o acesso ao uso para ver quanto tempo você passa no celular. Os dados ficam só no aparelho.")
        Spacer(Modifier.height(10.dp))
        Button(onClick = { Usage.openSettings(ctx) }) { Text("Permitir acesso") }
    } else {
        Card {
            Row(Modifier.fillMaxWidth()) {
                listOf("Hoje" to s.today, "Ontem" to s.yesterday, "Semana" to s.week).forEach { (l, v) ->
                    Column(Modifier.weight(1f)) {
                        Text(Usage.format(v), color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(l, color = C.muted, fontSize = 12.sp)
                    }
                }
            }
        }
        if (s.top.isNotEmpty()) Card("Mais usados hoje") {
            s.top.forEach { (label, ms) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(label, color = C.text, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(Usage.format(ms), color = C.muted)
                }
            }
        }
    }
}

@Composable
private fun UpdatesPage(vm: LumeViewModel) {
    val ctx = LocalContext.current
    Card("Versão instalada") {
        Text(BuildConfig.VERSION_NAME, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        when (val u = vm.update) {
            is UpdateState.Available -> Button(onClick = { vm.startUpdate(ctx) }) { Text("Instalar versão ${u.release.version}") }
            is UpdateState.Downloading -> Text("Baixando… ${(u.progress * 100).toInt()}%", color = C.text)
            UpdateState.Idle -> OutlinedButton(onClick = { vm.checkUpdate(manual = true) }, enabled = !vm.checkingUpdate) {
                Text(if (vm.checkingUpdate) "Verificando…" else "Verificar atualizações")
            }
        }
    }
    Note("As atualizações instalam por cima, sem perder nada.")
}

@Composable
private fun AboutPage() {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Amber))
            Column(Modifier.padding(start = 14.dp)) {
                Text("Lume", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Seu dia, mais leve. · versão ${BuildConfig.VERSION_NAME}", color = C.muted, fontSize = 13.sp)
            }
        }
    }
    Card { Note("Tela inicial com assistente de IA, chats, memória na nuvem e biblioteca de papéis de parede.") }
}

// ---------------- Lume por voz ----------------

@Composable
private fun VoicePage(vm: LumeViewModel) {
    val ctx = LocalContext.current
    var isAssistant by remember { mutableStateOf(com.lume.launcher.voice.Voice.isAssistant(ctx)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        isAssistant = com.lume.launcher.voice.Voice.isAssistant(ctx)
        onPauseOrDispose { }
    }
    HotwordCard(vm)
    Card("Botão de ligar e canto da tela") {
        Text(
            if (isAssistant) "✓ A Lume é o assistente do seu celular." else "Deixe a Lume como o assistente do celular para chamar ela de qualquer tela.",
            color = C.text
        )
        Spacer(Modifier.height(6.dp))
        Note("Depois, segure o botão de ligar (ou o botão Início, ou deslize de um canto de baixo da tela, depende do celular) e a Lume aparece ouvindo.")
        Spacer(Modifier.height(10.dp))
        if (isAssistant) OutlinedButton(onClick = { com.lume.launcher.voice.Voice.openAssistantSettings(ctx) }) { Text("Trocar assistente") }
        else Button(onClick = { com.lume.launcher.voice.Voice.openAssistantSettings(ctx) }) { Text("Definir a Lume como assistente") }
        if (!isAssistant) {
            Spacer(Modifier.height(6.dp))
            Note("Na tela que abrir, toque em “App assistente digital” (ou “Assistente padrão”) e escolha Lume. Em alguns Samsung: Configurações › Recursos avançados › Botão lateral › Pressionar e segurar › Assistente digital.")
        }
    }
    Card("Atalho na barra de cima") {
        Note("Puxe a barra de notificações e toque no bloco “Lume” para falar com ela em qualquer app.")
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = {
            val act = ctx as? android.app.Activity ?: return@OutlinedButton
            com.lume.launcher.voice.Voice.addTile(act) { vm.toast = it }
        }) { Text("Adicionar bloco “Lume”") }
    }
    VoiceChoiceCard(vm)
    Card("Conversa") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Responder em voz alta", color = C.text)
                Note("Quando você pergunta falando, a Lume responde falando.")
            }
            androidx.compose.material3.Switch(checked = vm.voiceSpeak, onCheckedChange = vm::changeVoiceSpeak)
        }
        Spacer(Modifier.height(10.dp))
        val prefs = remember { com.lume.launcher.data.Prefs(ctx) }
        var conv by remember { mutableStateOf(prefs.conversationMode) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Modo conversa (mãos livres)", color = C.text)
                Note("Ela envia sozinha quando você termina de falar e volta a ouvir depois de responder. Desligado: você corrige o texto e envia quando quiser.")
            }
            androidx.compose.material3.Switch(checked = conv, onCheckedChange = { conv = it; prefs.conversationMode = it })
        }
    }
    Button(onClick = { com.lume.launcher.voice.Voice.open(ctx) }, modifier = Modifier.padding(vertical = 8.dp)) { Text("Testar agora") }
    Card("Dica") {
        Note("Enquanto o microfone está ligado, a Lume vai escrevendo o que você fala e espera nas pausas. Pare quando quiser, corrija o texto e envie.")
    }
}

@Composable
private fun HotwordCard(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val prefs = remember { com.lume.launcher.data.Prefs(ctx) }
    var on by remember { mutableStateOf(prefs.hotword) }
    var mic by remember { mutableStateOf(com.lume.launcher.voice.Hotword.hasMic(ctx)) }
    var overlay by remember { mutableStateOf(com.lume.launcher.voice.Hotword.canOverlay(ctx)) }
    var model by remember { mutableStateOf(com.lume.launcher.voice.Hotword.modelReady(ctx)) }
    var progress by remember { mutableStateOf<Float?>(null) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        mic = com.lume.launcher.voice.Hotword.hasMic(ctx); overlay = com.lume.launcher.voice.Hotword.canOverlay(ctx)
        model = com.lume.launcher.voice.Hotword.modelReady(ctx)
        com.lume.launcher.voice.Hotword.sync(ctx)
        onPauseOrDispose { }
    }
    val micAsk = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { mic = it; com.lume.launcher.voice.Hotword.sync(ctx) }
    fun download() {
        if (progress != null) return
        progress = 0f
        scope.launch {
            runCatching { com.lume.launcher.voice.Hotword.downloadModel(ctx) { p -> scope.launch { progress = p } } }
                .onSuccess { model = true; com.lume.launcher.voice.Hotword.sync(ctx) }
                .onFailure { vm.toast = "Não deu para baixar: ${it.message}" }
            progress = null
        }
    }
    Card("Diga “Lume”") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Chamar pelo nome", color = C.text)
                Note("Com a tela ligada, diga “Lume” e ela aparece ouvindo. Funciona sem internet e nada sai do celular.")
            }
            androidx.compose.material3.Switch(checked = on, onCheckedChange = {
                on = it; prefs.hotword = it
                if (it && !mic) micAsk.launch(android.Manifest.permission.RECORD_AUDIO)
                if (it && !model) download()
                com.lume.launcher.voice.Hotword.sync(ctx)
            })
        }
        if (on) {
            Spacer(Modifier.height(10.dp))
            Step("Microfone", mic, "Permitir") { micAsk.launch(android.Manifest.permission.RECORD_AUDIO) }
            Step("Aparecer sobre outros apps", overlay, "Permitir") { com.lume.launcher.voice.Hotword.openOverlaySettings(ctx) }
            var sens by remember { mutableStateOf(prefs.hotwordSensitivity) }
            Spacer(Modifier.height(8.dp))
            Text("Sensibilidade", color = C.text, fontSize = 15.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Baixa", 1 to "Normal", 2 to "Alta").forEach { (k, l) ->
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(if (sens == k) Amber else C.text.copy(alpha = 0.07f))
                            .clickable { sens = k; prefs.hotwordSensitivity = k; com.lume.launcher.voice.HotwordService.instance?.refresh() }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) { Text(l, color = if (sens == k) Color(0xFF1A1300) else C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                }
            }
            Spacer(Modifier.height(4.dp))
            Note(when (sens) {
                0 -> "Baixa: só acorda com “Lume” bem claro e sozinho. Quase nunca ativa à toa, mas às vezes não ouve."
                2 -> "Alta: acorda até de longe ou com a voz baixa. Pode ativar à toa de vez em quando."
                else -> "Normal: acorda na hora em que ouve “Lume”, com a voz um pouco baixa também."
            })
            var screenOff by remember { mutableStateOf(prefs.hotwordScreenOff) }
            var double by remember { mutableStateOf(prefs.hotwordDouble) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ouvir com a tela desligada", color = C.text, fontSize = 15.sp)
                    Note("Diga “Lume” com o celular parado: a tela acende e ela aparece. Para mexer em apps, ela pede a digital ou o rosto. Gasta mais bateria.")
                }
                androidx.compose.material3.Switch(checked = screenOff, onCheckedChange = { screenOff = it; prefs.hotwordScreenOff = it; com.lume.launcher.voice.HotwordService.instance?.refresh() })
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Só com “Lume, Lume”", color = C.text, fontSize = 15.sp)
                    Note("Precisa dizer o nome duas vezes seguidas. Quase nunca ativa sozinha.")
                }
                androidx.compose.material3.Switch(checked = double, onCheckedChange = { double = it; prefs.hotwordDouble = it })
            }
            val p = progress
            if (p != null) {
                Text("Baixando o ouvido da Lume… ${(p * 100).toInt()}%", color = C.text, fontSize = 14.sp, modifier = Modifier.padding(vertical = 6.dp))
                androidx.compose.material3.LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            } else Step("Ouvido offline (32 MB, uma vez)", model, "Baixar") { download() }
            Spacer(Modifier.height(6.dp))
            Note(
                if (mic && overlay && model) "✓ Pronto! Diga “Lume”, faça uma pausa curta e espere o bip para falar o pedido. Ela solta o microfone quando outro app usa."
                else "Sem “Aparecer sobre outros apps” ela só abre quando você está na tela inicial."
            )
        }
    }
}

@Composable
private fun Step(label: String, ok: Boolean, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (ok) "✓" else "•", color = if (ok) Success else C.muted, fontSize = 16.sp, modifier = Modifier.width(22.dp))
        Text(label, color = C.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (!ok) TextButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun VoiceChoiceCard(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val prefs = remember { com.lume.launcher.data.Prefs(ctx) }
    val speaker = remember { com.lume.launcher.voice.Speaker(ctx, scope) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    var engine by remember { mutableStateOf(prefs.voiceEngine) }
    var natural by remember { mutableStateOf(prefs.naturalVoice) }
    var phoneVoice by remember { mutableStateOf(prefs.androidVoice) }
    var rate by remember { mutableStateOf(prefs.voiceRate) }
    var phoneVoices by remember { mutableStateOf<List<android.speech.tts.Voice>>(emptyList()) }
    LaunchedEffect(Unit) { repeat(10) { if (phoneVoices.isEmpty()) { kotlinx.coroutines.delay(300); phoneVoices = speaker.androidVoices() } } }
    val sample = "Oi${vm.firstName?.let { ", $it" } ?: ""}! Eu sou a Lume. Como posso te ajudar hoje?"

    Card("Voz da Lume") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("natural" to "Natural (IA)", "android" to "Do celular").forEach { (k, l) ->
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(if (engine == k) Amber else C.text.copy(alpha = 0.07f))
                        .clickable { engine = k; prefs.voiceEngine = k }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(l, color = if (engine == k) Color(0xFF1A1300) else C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Note(if (engine == "natural") "Vozes do Gemini, que soam como gente. Precisam de internet; sem ela, a Lume usa a voz do celular."
            else "Voz instalada no celular: funciona sem internet e responde na hora.")
        Spacer(Modifier.height(8.dp))
        if (engine == "natural") {
            com.lume.launcher.voice.Speaker.NATURAL_VOICES.forEach { (id, desc) ->
                VoiceRow(id, desc, natural == id, onPick = { natural = id; prefs.naturalVoice = id }) {
                    natural = id; prefs.naturalVoice = id; speaker.speak(sample)
                }
            }
        } else {
            if (phoneVoices.isEmpty()) Note("Carregando as vozes do celular…")
            phoneVoices.take(8).forEachIndexed { i, v ->
                val desc = (if (v.isNetworkConnectionRequired) "precisa de internet" else "sem internet") + if (v.quality >= 400) " · alta qualidade" else ""
                VoiceRow("Voz ${i + 1}", desc, phoneVoice == v.name || (phoneVoice == null && i == 0), onPick = { phoneVoice = v.name; prefs.androidVoice = v.name }) {
                    phoneVoice = v.name; prefs.androidVoice = v.name; speaker.speak(sample)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Velocidade", color = C.text, fontSize = 14.sp)
            androidx.compose.material3.Slider(
                value = rate, onValueChange = { rate = it }, valueRange = 0.7f..1.5f,
                onValueChangeFinished = { prefs.voiceRate = rate; speaker.speak(sample) }
            )
        }
    }
}

@Composable
private fun VoiceRow(name: String, desc: String, selected: Boolean, onPick: () -> Unit, onListen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onPick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.RadioButton(selected = selected, onClick = onPick)
        Column(Modifier.weight(1f)) {
            Text(name, color = C.text, fontSize = 15.sp)
            Text(desc, color = C.muted, fontSize = 12.sp)
        }
        TextButton(onClick = onListen) { Text("▶ Ouvir") }
    }
}

// ---------------- Permissões ----------------

private class Perm(val title: String, val why: String, val runtime: String? = null, val ok: () -> Boolean, val open: () -> Unit)

private fun permissionList(ctx: android.content.Context): List<Perm> {
    fun granted(p: String) = ctx.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val pkgUri = android.net.Uri.parse("package:" + ctx.packageName)
    val list = mutableListOf(
        Perm("Controlar apps (Acessibilidade)", "Entrar no WhatsApp, procurar a pessoa, abrir a conversa e escrever a mensagem por você.",
            ok = { com.lume.launcher.agent.LumeControlService.isEnabled(ctx) }, open = { com.lume.launcher.agent.LumeControlService.openSettings(ctx) }),
        Perm("Microfone", "Ouvir quando você fala com a Lume e o “Lume” para chamar.", android.Manifest.permission.RECORD_AUDIO,
            ok = { granted(android.Manifest.permission.RECORD_AUDIO) }, open = {}),
        Perm("Aparecer sobre outros apps", "Abrir a janela da Lume por cima de qualquer app.",
            ok = { com.lume.launcher.voice.Hotword.canOverlay(ctx) }, open = { com.lume.launcher.voice.Hotword.openOverlaySettings(ctx) }),
        Perm("Assistente do celular", "Abrir a Lume segurando o botão de ligar ou o botão Início.",
            ok = { com.lume.launcher.voice.Voice.isAssistant(ctx) }, open = { com.lume.launcher.voice.Voice.openAssistantSettings(ctx) }),
        Perm("Tela inicial padrão", "A Lume como a tela principal do celular.",
            ok = { isDefaultLauncher(ctx) }, open = { open(ctx, Intent(Settings.ACTION_HOME_SETTINGS)) }),
        Perm("Contatos", "Achar pessoas da agenda para SMS e ligações.", android.Manifest.permission.READ_CONTACTS,
            ok = { granted(android.Manifest.permission.READ_CONTACTS) }, open = {}),
        Perm("Fazer ligações", "Ligar direto quando você pede “Lume, liga para…”.", android.Manifest.permission.CALL_PHONE,
            ok = { granted(android.Manifest.permission.CALL_PHONE) }, open = {}),
        Perm("Acesso ao uso", "Tempo de tela e apps parados na Limpeza.",
            ok = { Usage.hasAccess(ctx) }, open = { Usage.openSettings(ctx) }),
        Perm("Instalar atualizações", "Atualizar a Lume sozinha quando sair versão nova.",
            ok = { ctx.packageManager.canRequestPackageInstalls() },
            open = { open(ctx, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri)) }),
        Perm("Funcionar em segundo plano", "Não deixar a economia de bateria desligar o “Lume” e os avisos da rotina.",
            ok = { ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) },
            open = { open(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)) }),
    )
    if (android.os.Build.VERSION.SDK_INT >= 33) list.add(2, Perm("Notificações", "Avisos da rotina, lembretes e do “Lume” ligado.",
        android.Manifest.permission.POST_NOTIFICATIONS, ok = { granted(android.Manifest.permission.POST_NOTIFICATIONS) }, open = {}))
    return list
}

@Composable
private fun PermissionsPage() {
    val ctx = LocalContext.current
    val perms = remember { permissionList(ctx) }
    var tick by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { tick++ }
    val states = remember(tick) { perms.map { it.ok() } }
    val done = states.count { it }
    fun request(p: Perm) { if (p.runtime != null) ask.launch(arrayOf(p.runtime)) else p.open() }
    fun next() {
        val runtimeMissing = perms.filterIndexed { i, p -> p.runtime != null && !states[i] }.mapNotNull { it.runtime }
        if (runtimeMissing.isNotEmpty()) ask.launch(runtimeMissing.toTypedArray())
        else perms.filterIndexed { i, _ -> !states[i] }.firstOrNull()?.open?.invoke()
    }

    Card {
        Text(if (done == perms.size) "✓ Tudo liberado!" else "$done de ${perms.size} liberadas", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.LinearProgressIndicator(progress = { done / perms.size.toFloat() }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Note("Aqui estão todas as permissões para a Lume fazer o que você pede no celular. Toque em cada uma, libere e volte: a lista atualiza sozinha.")
        if (done < perms.size) {
            Spacer(Modifier.height(10.dp))
            Button(onClick = ::next) { Text("Liberar a próxima") }
        }
    }
    perms.forEachIndexed { i, p ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(C.card)
                .clickable { request(p) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(if (states[i]) Success.copy(alpha = 0.2f) else Warn.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Text(if (states[i]) "✓" else "!", color = if (states[i]) Success else Warn, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(p.title, color = C.text, fontSize = 15.sp)
                Text(p.why, color = C.muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
            if (!states[i]) Text("Liberar", color = C.accentText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }

    val prefs = remember { com.lume.launcher.data.Prefs(ctx) }
    var auto by remember { mutableStateOf(prefs.autoSend) }
    Card("Quando a Lume mexe nos apps") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Fazer sem perguntar", color = C.text)
                Note(if (auto) "Ela já envia mensagens e faz as ligações sozinha." else "Antes de enviar, ligar ou publicar, ela mostra um botão para você confirmar.")
            }
            androidx.compose.material3.Switch(checked = auto, onCheckedChange = { auto = it; prefs.autoSend = it })
        }
        Spacer(Modifier.height(8.dp))
        Note("Escolha os apps em Configurações › Apps liberados. Ela só age quando você pede, e nunca digita senhas nem mexe em pagamentos.")
    }
    Card("Não consegue ativar “Controlar apps”?") {
        Note("No Android 13 ou mais novo, apps instalados fora da Play Store vêm com essa opção bloqueada. Para liberar:\n1. Toque no botão abaixo (abre as informações da Lume).\n2. Toque nos três pontinhos ⋮ no canto de cima.\n3. Toque em “Permitir configurações restritas” e confirme.\n4. Volte aqui e ative “Controlar apps”.")
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName))) }) {
            Text("Abrir informações da Lume")
        }
    }
}

// ---------------- Privacidade e aprendizado ----------------

@Composable
private fun AllowedAppsPage(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val prefs = remember { com.lume.launcher.data.Prefs(ctx) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    var learning by remember { mutableStateOf(prefs.learning) }
    var blocked by remember { mutableStateOf(prefs.blockedApps) }
    val control = remember { com.lume.launcher.agent.LumeControlService.isEnabled(ctx) }
    val learned = remember(tick) { com.lume.launcher.agent.Learner.summary(ctx) }

    Card {
        Text("A Lume mexe em qualquer app por você", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Note("Peça: “cria um e-mail para…”, “faz meu currículo no Canva”, “pergunta no ChatGPT…”, “liga o modo avião”. Ela abre o app, olha a tela e toca por você, e pede confirmação antes de enviar, ligar, publicar ou apagar. Também lê a tela quando você pergunta sobre ela.")
        if (!control) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { com.lume.launcher.agent.LumeControlService.openSettings(ctx) }) { Text("Ativar “Controlar apps” primeiro") }
        }
    }

    Card("Modo aprendizagem") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Aprender com o meu uso", color = C.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = learning, onCheckedChange = { learning = it; prefs.learning = it })
        }
        Spacer(Modifier.height(4.dp))
        Note("Enquanto você usa o celular, a Lume anota ONDE você toca em cada app (o nome do botão e a tela) para aprender a fazer igual — ex.: onde fica a ligação de vídeo no WhatsApp ou como exportar no CapCut. Ela não guarda o que você digita, senhas nem conversas, e nunca olha banco, galeria ou senhas. Fica só neste celular.")
        if (learned.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            learned.take(30).forEach { a ->
                var expanded by remember(a.pkg) { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp)) {
                    Text(a.label, color = C.text, fontSize = 15.sp)
                    Text("${a.taps} toques · ${a.traces} caminhos · ${a.recipes} tarefas feitas" + if (a.notes.isNotBlank()) " · manual pronto" else "", color = C.muted, fontSize = 12.sp)
                    if (expanded) {
                        Spacer(Modifier.height(4.dp))
                        Note(a.notes.ifBlank { "Ainda juntando exemplos. O manual deste app se organiza sozinho com o uso (ou toque em Organizar agora)." })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { scope.launch { com.lume.launcher.agent.Learner.digest(ctx, a.pkg); tick++ } }) { Text("Organizar agora") }
                            OutlinedButton(onClick = { com.lume.launcher.agent.Learner.forget(ctx, a.pkg); tick++ }) { Text("Esquecer") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { com.lume.launcher.agent.Learner.forget(ctx, null); tick++ }) { Text("Apagar todo o aprendizado") }
        } else {
            Spacer(Modifier.height(6.dp))
            Note(if (control) "Ainda não aprendeu nada: use seus apps normalmente que ela vai aprendendo." else "Ligue “Controlar apps” para ela poder aprender.")
        }
    }

    Card("Onde a Lume pode olhar e mexer") {
        Note("Bancos, pagamentos, carteiras, investimentos, galeria de fotos e senhas ficam SEMPRE de fora (cadeado). Desligue qualquer outro app que você também queira esconder dela.")
    }
    val sorted = remember(vm.apps, blocked) {
        vm.apps.distinctBy { it.pkg }.map { it to com.lume.launcher.agent.Privacy.reason(ctx, it.pkg) }
            .sortedWith(compareBy({ it.second == null }, { it.first.label.lowercase() }))
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(C.card)) {
        sorted.forEach { (app, why) ->
            val locked = why != null && why != "bloqueado por você"
            val on = why == null
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !locked) {
                    blocked = if (on) blocked + app.pkg else blocked - app.pkg; prefs.blockedApps = blocked
                }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.Image(app.icon, null, Modifier.size(36.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(app.label, color = C.text, fontSize = 15.sp)
                    if (locked) Text("🔒 Nunca (${why})", color = C.muted, fontSize = 12.sp)
                }
                if (!locked) androidx.compose.material3.Switch(checked = on, onCheckedChange = {
                    blocked = if (it) blocked - app.pkg else blocked + app.pkg; prefs.blockedApps = blocked
                })
            }
        }
    }
}

// ---------------- Backup ----------------

private fun backupSubtitle(vm: LumeViewModel): String =
    if (vm.lastBackup > 0) "Último: " + dateText(vm.lastBackup) else if (vm.cloudOn) "Salvar na nuvem" else "Salvar rotina, chats e memória"

private fun dateText(ms: Long): String {
    val d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
    val today = java.time.LocalDate.now()
    val day = when (d.toLocalDate()) {
        today -> "hoje"
        today.minusDays(1) -> "ontem"
        else -> d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    }
    return "$day às " + d.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
}

@Composable
private fun BackupPage(vm: LumeViewModel, onPickAccount: () -> Unit) {
    LaunchedEffect(vm.cloudOn) { vm.refreshCloudBackup() }
    var confirmCloud by remember { mutableStateOf(false) }
    val save = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(vm::exportBackup) }
    val load = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(vm::importBackup) }
    val busy = vm.backupBusy

    Card("☁️ Na nuvem") {
        if (vm.cloudOn) {
            val b = vm.cloudBackup
            Text(if (b != null) "Último backup: ${dateText(b.createdAt)}" else "Nenhum backup na nuvem ainda.", color = C.text)
            if (b != null) Note("${b.device} · ${b.routines} horários · ${b.chats} chats")
            Spacer(Modifier.height(4.dp))
            Note("Automático: a Lume salva sozinha uma vez por dia na sua conta ${vm.account ?: "Google"}.")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::backupNow, enabled = busy == null) { Text(busy ?: "Salvar agora") }
                if (b != null) OutlinedButton(onClick = { confirmCloud = true }, enabled = busy == null) { Text("Restaurar") }
            }
        } else {
            Note("Entre com Google e a Lume guarda o backup na sua conta. No celular novo é só entrar com a mesma conta que ela pergunta se quer restaurar.")
            Spacer(Modifier.height(10.dp))
            Button(onClick = onPickAccount, enabled = !vm.signingIn && vm.cloudAvailable) { Text(if (vm.signingIn) "Entrando…" else "Entrar com Google") }
        }
    }
    Card("📄 Em arquivo") {
        Note("Salve um arquivo de backup no celular, no Google Drive ou mande para você mesmo. Funciona sem conta.")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { save.launch("lume-backup-${java.time.LocalDate.now()}.json") }, enabled = busy == null) { Text("Salvar arquivo") }
            OutlinedButton(onClick = { load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = busy == null) { Text("Restaurar arquivo") }
        }
    }
    Card("O que vai no backup") {
        listOf("⏰ Rotina (horários e avisos)", "💬 Chats com a Lume", "💡 Memória da Lume", "⭐ Apps favoritos e preferências").forEach {
            Text(it, color = C.text, modifier = Modifier.padding(vertical = 3.dp))
        }
        Spacer(Modifier.height(6.dp))
        Note("Restaurar nunca apaga nada: só coloca de volta o que estiver faltando.")
    }

    if (confirmCloud) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmCloud = false },
        title = { Text("Restaurar backup?") },
        text = { Text("Os horários, chats e memórias do backup voltam para este celular. Nada do que já está aqui será apagado.") },
        confirmButton = { TextButton(onClick = { confirmCloud = false; vm.restoreFromCloud() }) { Text("Restaurar") } },
        dismissButton = { TextButton(onClick = { confirmCloud = false }) { Text("Cancelar") } },
    )
}

// ---------------- Limpeza ----------------

@Composable
private fun CleanupPage(vm: LumeViewModel) {
    val ctx = LocalContext.current
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        vm.loadCleanup() // volta da tela de desinstalar: atualiza a lista
        onPauseOrDispose { }
    }
    val list = vm.unusedApps
    when {
        !vm.hasUsageAccess -> Card("Permissão") {
            Note("Para saber quais apps você não abre, a Lume precisa do acesso ao uso (o mesmo do Tempo de tela). Os dados ficam só no celular.")
            Spacer(Modifier.height(10.dp))
            Button(onClick = { Usage.openSettings(ctx) }) { Text("Permitir acesso") }
        }
        list == null -> Card { Note("Procurando apps parados…") }
        list.isEmpty() -> Card {
            Text("🎉 Tudo limpo!", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Note("Nenhum app parado há mais de ${com.lume.launcher.data.Cleanup.DAYS} dias.")
        }
        else -> {
            val total = list.sumOf { it.bytes }
            Card {
                Text("${list.size} app${if (list.size > 1) "s" else ""} parado${if (list.size > 1) "s" else ""}", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (total > 0) Text("Desinstalando, libera cerca de ${com.lume.launcher.data.Cleanup.size(total)}", color = C.accentText, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Note("Apps que você não abre há mais de ${com.lume.launcher.data.Cleanup.DAYS} dias. Toque em Manter para não ver mais um app aqui.")
            }
            Card {
                list.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = C.text.copy(alpha = 0.06f), modifier = Modifier.padding(vertical = 4.dp))
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.Image(a.icon, null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(a.label, color = C.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(com.lume.launcher.data.Cleanup.idleText(a), com.lume.launcher.data.Cleanup.size(a.bytes)).filter { it.isNotBlank() }.joinToString(" · "),
                                color = C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Manter", color = C.accentText, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(6.dp)).clickable { vm.keepApp(a.pkg) }.padding(vertical = 2.dp)
                            )
                        }
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(Warn.copy(alpha = 0.15f))
                                .clickable { com.lume.launcher.data.Apps.uninstall(ctx, a.pkg) }.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) { Text("Desinstalar", color = Warn, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                    }
                }
            }
        }
    }
}

// ---------------- Utilidades ----------------

private fun isDefaultLauncher(ctx: android.content.Context) =
    ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == ctx.packageName

private fun open(ctx: android.content.Context, i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

private val IconGrid: ImageVector by lazy {
    svgIcon("Grid", "M4,4h4v4H4z M10,4h4v4h-4z M16,4h4v4h-4z M4,10h4v4H4z M10,10h4v4h-4z M16,10h4v4h-4z M4,16h4v4H4z M10,16h4v4h-4z M16,16h4v4h-4z")
}

private fun svgIcon(name: String, d: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.White)).build()

val IconImage by lazy { svgIcon("image", "M21,19V5c0,-1.1 -0.9,-2 -2,-2H5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2zM8.5,13.5l2.5,3.01L14.5,12l4.5,6H5l3.5,-4.5z") }
private val IconSparkles by lazy { svgIcon("sparkles", "M19,9l1.25,-2.75L23,5l-2.75,-1.25L19,1l-1.25,2.75L15,5l2.75,1.25L19,9zM11.5,9.5L9,4 6.5,9.5 1,12l5.5,2.5L9,20l2.5,-5.5L17,12l-5.5,-2.5zM19,15l-1.25,2.75L15,19l2.75,1.25L19,23l1.25,-2.75L23,19l-2.75,-1.25L19,15z") }
private val IconBulb by lazy { svgIcon("bulb", "M9,21c0,0.55 0.45,1 1,1h4c0.55,0 1,-0.45 1,-1v-1H9v1zM12,2C8.14,2 5,5.14 5,9c0,2.38 1.19,4.47 3,5.74V17c0,0.55 0.45,1 1,1h6c0.55,0 1,-0.45 1,-1v-2.26c1.81,-1.27 3,-3.36 3,-5.74 0,-3.86 -3.14,-7 -7,-7z") }
private val IconCloud by lazy { svgIcon("cloud", "M19.35,10.04C18.67,6.59 15.64,4 12,4 9.11,4 6.6,5.64 5.35,8.04 2.34,8.36 0,10.91 0,14c0,3.31 2.69,6 6,6h13c2.76,0 5,-2.24 5,-5 0,-2.64 -2.05,-4.78 -4.65,-4.96z") }
private val IconBroom by lazy { svgIcon("broom", "M15,16h4v2h-4zM15,8h7v2h-7zM15,12h6v2h-6zM3,18c0,1.1 0.9,2 2,2h6c1.1,0 2,-0.9 2,-2L13,8L3,8v10zM14,5h-3l-1,-1L6,4L5,5L2,5v2h12z") }
private val IconTimer by lazy { svgIcon("timer", "M15,1H9v2h6V1zM11,14h2V8h-2v6zM19.03,7.39l1.42,-1.42c-0.43,-0.51 -0.9,-0.99 -1.41,-1.41l-1.42,1.42C16.07,4.74 14.12,4 12,4c-4.97,0 -9,4.03 -9,9s4.02,9 9,9 9,-4.03 9,-9c0,-2.12 -0.74,-4.07 -1.97,-5.61zM12,20c-3.87,0 -7,-3.13 -7,-7s3.13,-7 7,-7 7,3.13 7,7 -3.13,7 -7,7z") }
