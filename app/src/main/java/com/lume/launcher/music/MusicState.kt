package com.lume.launcher.music

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lume.launcher.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Aba de música: busca no YouTube e toca pelo player oficial (IFrame API) dentro de um WebView.
 * O player só toca com a aba aberta e visível (regras do YouTube).
 */
class MusicState(private val app: Application, private val scope: CoroutineScope, private val onToast: (String) -> Unit) {
    private val sp = app.getSharedPreferences("music", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    var query by mutableStateOf("")
    var results by mutableStateOf<List<Track>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var searchError by mutableStateOf<String?>(null)
        private set
    var lastSearch by mutableStateOf<String?>(null)
        private set

    var queue by mutableStateOf<List<Track>>(emptyList())
        private set
    var index by mutableStateOf(-1)
        private set
    val current: Track? get() = queue.getOrNull(index)
    var playing by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set
    var position by mutableStateOf(0f)
        private set
    var duration by mutableStateOf(0f)
        private set

    var recents by mutableStateOf(Track.listFromJson(sp.getString("recents", null)))
        private set
    var likes by mutableStateOf(Track.listFromJson(sp.getString("likes", null)))
        private set

    private val apiKey get() = BuildConfig.YOUTUBE_API_KEY.ifBlank { BuildConfig.GEMINI_API_KEY }

    // ---------- Busca ----------
    fun search(q: String = query) {
        val text = q.trim()
        if (text.isEmpty()) return
        query = text
        lastSearch = text
        searching = true
        searchError = null
        scope.launch {
            try {
                results = if (apiKey.isBlank() && BuildConfig.DEBUG) demoTracks() else YouTube.search(apiKey, text)
                if (results.isEmpty()) searchError = "Nada encontrado para “$text”."
            } catch (e: Exception) {
                results = emptyList()
                searchError = e.message ?: "Erro na busca."
            } finally {
                searching = false
            }
        }
    }

    fun clearSearch() {
        query = ""; results = emptyList(); searchError = null; lastSearch = null
    }

    // ---------- Reprodução ----------
    fun play(track: Track, list: List<Track> = listOf(track)) {
        val i = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        queue = if (list.isEmpty()) listOf(track) else list
        index = i
        loadCurrent()
    }

    private fun loadCurrent() {
        val t = current ?: return
        position = 0f; duration = 0f; buffering = true
        addRecent(t)
        if (pageLoaded) js("load('${t.id}')") else pendingId = t.id
    }

    fun toggle() {
        if (current == null) return
        js(if (playing) "player.pauseVideo()" else "player.playVideo()")
    }

    fun pause() {
        if (playing || buffering) js("if(ready)player.pauseVideo()")
    }

    fun next() {
        if (queue.isEmpty()) return
        if (index < queue.lastIndex) { index++; loadCurrent() }
        else { js("if(ready)player.pauseVideo()"); playing = false }
    }

    fun previous() {
        if (position > 4f || index <= 0) { seekTo(0f); return }
        index--; loadCurrent()
    }

    fun seekTo(sec: Float) {
        position = sec
        js("player.seekTo($sec,true)")
    }

    // ---------- Curtidas e recentes ----------
    fun isLiked(t: Track) = likes.any { it.id == t.id }

    fun toggleLike(t: Track) {
        likes = if (isLiked(t)) likes.filterNot { it.id == t.id } else listOf(t) + likes
        sp.edit().putString("likes", Track.listToJson(likes)).apply()
    }

    private fun addRecent(t: Track) {
        recents = (listOf(t) + recents.filterNot { it.id == t.id }).take(20)
        sp.edit().putString("recents", Track.listToJson(recents)).apply()
    }

    // ---------- Player (WebView) ----------
    private var web: WebView? = null
    private var pageLoaded = false
    private var pendingId: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun webView(): WebView {
        web?.let { (it.parent as? ViewGroup)?.removeView(it); return it }
        return WebView(app).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(android.graphics.Color.BLACK)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    pageLoaded = true
                    pendingId?.let { evaluateJavascript("load('$it')", null); pendingId = null }
                }
            }
            addJavascriptInterface(Bridge(), "Android")
            loadDataWithBaseURL("https://${app.packageName}", HTML.replace("ORIGIN", "https://${app.packageName}"), "text/html", "utf-8", null)
            web = this
        }
    }

    private fun js(code: String) {
        main.post { web?.evaluateJavascript(code, null) }
    }

    private inner class Bridge {
        @JavascriptInterface fun onState(s: Int) = main.post {
            // -1 não iniciado, 0 fim, 1 tocando, 2 pausado, 3 carregando, 5 pronto
            playing = s == 1
            buffering = s == 3
            if (s == 0) next()
        }.let { }

        @JavascriptInterface fun onTime(cur: Double, dur: Double) = main.post {
            position = cur.toFloat(); duration = dur.toFloat()
        }.let { }

        @JavascriptInterface fun onError(code: Int) = main.post {
            buffering = false
            onToast(
                if (code == 101 || code == 150 || code == 100) "Essa música não pode tocar fora do YouTube. Pulando…"
                else "Não foi possível tocar essa música (erro $code)."
            )
            next()
        }.let { }
    }

    private fun demoTracks() = listOf(
        Track("K4DyBUG242c", "Cartoon - On & On (feat. Daniel Levi)", "NoCopyrightSounds"),
        Track("bM7SZ5SBzyY", "Alan Walker - Fade", "NoCopyrightSounds"),
        Track("jfKfPfyJRdk", "lofi hip hop radio - beats to relax/study to", "Lofi Girl"),
    )

    companion object {
        private val HTML = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;padding:0;background:#000;height:100%;overflow:hidden}#p{position:absolute;inset:0;width:100%;height:100%}</style>
</head><body><div id="p"></div>
<script>
var player,ready=false,pending=null;
var tag=document.createElement('script');tag.src='https://www.youtube.com/iframe_api';document.head.appendChild(tag);
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{width:'100%',height:'100%',
    playerVars:{playsinline:1,controls:0,rel:0,fs:0,iv_load_policy:3,disablekb:1,origin:'ORIGIN'},
    events:{
      onReady:function(){ready=true;if(pending){player.loadVideoById(pending);pending=null}},
      onStateChange:function(e){Android.onState(e.data)},
      onError:function(e){Android.onError(e.data)}
    }});
  setInterval(function(){if(ready&&player.getCurrentTime){Android.onTime(player.getCurrentTime()||0,player.getDuration()||0)}},500);
}
function load(id){if(!ready){pending=id;return}player.loadVideoById(id)}
</script></body></html>
"""
    }
}
