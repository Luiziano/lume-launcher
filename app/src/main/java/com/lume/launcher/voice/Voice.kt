package com.lume.launcher.voice

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.lume.launcher.R

/** Bloco "Lume" nas configurações rápidas (puxar a barra de cima): chama a Lume em qualquer tela. */
class LumeTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Lume"
            if (Build.VERSION.SDK_INT >= 29) subtitle = "Falar"
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val open = {
            val i = Intent(this, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34)
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            else @Suppress("DEPRECATION") startActivityAndCollapse(i)
        }
        if (isLocked) unlockAndRun { open() } else open()
    }
}

object Voice {
    /** A Lume é o "app assistente digital" do celular (botão de ligar / canto da tela abrem ela). */
    fun isAssistant(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 29) runCatching { ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT) }.getOrDefault(false)
        else Settings.Secure.getString(ctx.contentResolver, "assistant")?.contains(ctx.packageName) == true

    /** Abre a tela do Android onde se escolhe o assistente digital. */
    fun openAssistantSettings(ctx: Context) {
        val tries = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        tries.firstOrNull { i -> runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    val canAddTile get() = Build.VERSION.SDK_INT >= 33

    /** Android 13+: pede para colocar o bloco "Lume" nas configurações rápidas (um toque em "Adicionar"). */
    fun addTile(activity: Activity, done: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 33) { done("Puxe a barra de cima, toque no lápis e arraste o bloco “Lume”."); return }
        val sbm = activity.getSystemService(StatusBarManager::class.java)
        sbm.requestAddTileService(
            ComponentName(activity, LumeTileService::class.java), "Lume",
            Icon.createWithResource(activity, R.drawable.ic_notify), activity.mainExecutor
        ) { result ->
            done(
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Pronto! Puxe a barra de cima e toque em “Lume”."
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "O bloco “Lume” já está nas configurações rápidas."
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "Tudo bem, não foi adicionado."
                    else -> "Puxe a barra de cima, toque no lápis e arraste o bloco “Lume”."
                }
            )
        }
    }

    /** Abre a janela da Lume (para testar). */
    fun open(ctx: Context) {
        ctx.startActivity(Intent(ctx, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
