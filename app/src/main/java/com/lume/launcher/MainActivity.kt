package com.lume.launcher

import android.accounts.AccountManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.lume.launcher.ui.LumeRoot
import com.lume.launcher.ui.LumeTheme

class MainActivity : ComponentActivity() {
    private val vm: LumeViewModel by viewModels()

    private val accountPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.let(vm::onAccountChosen)
    }

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
            if (vm.screen != Screen.Chat) vm.newChat()
            vm.screen = Screen.Chat
            vm.send(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        openFrom(intent)
        setContent {
            LumeTheme {
                LumeRoot(vm, onPickAccount = ::pickAccount, onVoice = ::startVoice)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshApps()
        vm.refreshUsage()
        vm.checkUpdate(manual = false)
        vm.loadRoutines()
        vm.bindReminderUpdates()
        vm.autoBackup()
    }

    /** Veio de fora: aviso da rotina, janela de voz ("continuar no chat") ou a IA abrindo a Limpeza. */
    private fun openFrom(intent: Intent?): Boolean {
        val target = intent?.getStringExtra(com.lume.launcher.routine.Reminders.EXTRA_OPEN) ?: return false
        intent.removeExtra(com.lume.launcher.routine.Reminders.EXTRA_OPEN)
        if (vm.screen == Screen.Login) return true
        when (target) {
            "rotina" -> vm.screen = Screen.Routine
            "chat" -> intent.getLongExtra(com.lume.launcher.voice.AssistActivity.EXTRA_CHAT, -1L).takeIf { it > 0 }
                ?.let(vm::openChatFromOutside) ?: run { vm.screen = Screen.Chat }
            "limpeza", "backup", "voz" -> { vm.settingsPageRequest = target; vm.screen = Screen.Settings }
            else -> return false
        }
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (openFrom(intent)) return
        // Botão Home pressionado com o launcher aberto: volta para a tela inicial.
        if (vm.screen != Screen.Login) vm.screen = Screen.Home
    }

    /** Entrar com Google (liga a nuvem). Sem Firebase no APK, usa a lista de contas do celular. */
    private fun pickAccount() = vm.signInWithGoogle(this, ::pickLocalAccount)

    /** Mostra as contas Google já cadastradas no celular: um toque e pronto. */
    private fun pickLocalAccount() {
        val i = AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null)
        runCatching { accountPicker.launch(i) }
            .onFailure { Toast.makeText(this, "Não foi possível abrir as contas do celular", Toast.LENGTH_LONG).show() }
    }

    private fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale com a Lume")
        runCatching { speech.launch(i) }
            .onFailure { Toast.makeText(this, "Reconhecimento de voz indisponível", Toast.LENGTH_LONG).show() }
    }
}
