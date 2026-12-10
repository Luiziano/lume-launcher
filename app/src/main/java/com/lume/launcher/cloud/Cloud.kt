package com.lume.launcher.cloud

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.lume.launcher.data.Memory
import kotlinx.coroutines.tasks.await

/**
 * A "nuvem" da Lume: o cérebro da IA. Cada pessoa entra com a conta Google e tem a sua pasta:
 *
 *   users/{uid}                 nome, e-mail, última vez que abriu
 *   users/{uid}/memories/{id}   tudo o que a Lume aprendeu (texto + tipo)
 *   users/{uid}/insights/apps   apps mais usados (hoje e na semana)
 *
 * As regras do Firestore só deixam cada conta ler e escrever a própria pasta.
 * Se o APK foi gerado sem a configuração do Firebase, tudo aqui fica desligado e a Lume
 * continua funcionando só com o banco local.
 */
object Cloud {
    class CloudException(message: String) : Exception(message)

    private var ready = false

    fun init(ctx: Context): Boolean {
        if (ready) return true
        ready = runCatching { FirebaseApp.getApps(ctx).isNotEmpty() || FirebaseApp.initializeApp(ctx) != null }.getOrDefault(false)
        return ready
    }

    val available get() = ready
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()

    val uid: String? get() = if (ready) auth.currentUser?.uid else null
    val email: String? get() = if (ready) auth.currentUser?.email else null
    val displayName: String? get() = if (ready) auth.currentUser?.displayName else null

    /** Entrar com Google: aparece a lista de contas do celular, um toque e pronto. */
    suspend fun signIn(activity: Activity): String {
        if (!ready) throw CloudException("A nuvem não está configurada nesta versão.")
        val clientId = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
            .takeIf { it != 0 }?.let(activity::getString) ?: throw CloudException("Login com Google não configurado.")
        val cm = CredentialManager.create(activity)
        suspend fun ask(onlyAuthorized: Boolean) = cm.getCredential(
            activity,
            GetCredentialRequest.Builder().addCredentialOption(
                GetGoogleIdOption.Builder()
                    .setServerClientId(clientId)
                    .setFilterByAuthorizedAccounts(onlyAuthorized)
                    .setAutoSelectEnabled(onlyAuthorized)
                    .build()
            ).build()
        )
        val result = try {
            try { ask(true) } catch (_: NoCredentialException) { ask(false) }
        } catch (_: GetCredentialCancellationException) {
            throw CloudException("Login cancelado.")
        } catch (e: NoCredentialException) {
            throw CloudException("Nenhuma conta Google no celular.")
        }
        val token = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
        val user = auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await().user
            ?: throw CloudException("Não foi possível entrar.")
        db.collection("users").document(user.uid).set(
            mapOf("email" to user.email, "name" to user.displayName, "lastSeen" to FieldValue.serverTimestamp()),
            SetOptions.merge()
        ).await()
        return user.email ?: user.uid
    }

    fun signOut() { if (ready) auth.signOut() }

    private fun memoriesRef(uid: String) = db.collection("users").document(uid).collection("memories")

    suspend fun memories(): List<Memory> {
        val u = uid ?: return emptyList()
        return memoriesRef(u).orderBy("createdAt", Query.Direction.ASCENDING).get().await().documents.map {
            Memory(it.id, it.getString("text").orEmpty(), it.getString("kind") ?: "geral", it.getLong("createdAt") ?: 0L)
        }.filter { it.text.isNotBlank() }
    }

    suspend fun addMemory(text: String, kind: String, createdAt: Long = System.currentTimeMillis()) {
        val u = uid ?: return
        memoriesRef(u).add(mapOf("text" to text, "kind" to kind, "createdAt" to createdAt)).await()
    }

    suspend fun deleteMemory(id: String) {
        val u = uid ?: return
        memoriesRef(u).document(id).delete().await()
    }

    // ---------- Backup ----------
    // users/{uid}/backup/main: { data: bytes (JSON compactado), createdAt, device, routines, chats }
    private fun backupRef(uid: String) = db.collection("users").document(uid).collection("backup").document("main")

    /** Salva o backup (JSON já pronto). Se passar do limite de 1 MB, corta as conversas mais antigas. */
    suspend fun saveBackup(json: org.json.JSONObject) {
        val u = uid ?: throw CloudException("Entre com Google para usar o backup na nuvem.")
        var bytes = com.lume.launcher.data.Backup.gzip(json.toString())
        val chats = json.optJSONArray("chats")
        while (bytes.size > 900_000 && chats != null && chats.length() > 0) {
            chats.remove(chats.length() - 1) // o último é o chat mais antigo
            bytes = com.lume.launcher.data.Backup.gzip(json.toString())
        }
        val info = com.lume.launcher.data.Backup.info(json)
        backupRef(u).set(
            mapOf(
                "data" to com.google.firebase.firestore.Blob.fromBytes(bytes),
                "createdAt" to info.createdAt,
                "device" to info.device,
                "routines" to info.routines,
                "chats" to info.chats,
            )
        ).await()
    }

    /** Só os dados do último backup (sem baixar tudo). */
    suspend fun backupInfo(): com.lume.launcher.data.Backup.Info? {
        val u = uid ?: return null
        val d = backupRef(u).get().await()
        if (!d.exists()) return null
        return com.lume.launcher.data.Backup.Info(
            d.getLong("createdAt") ?: 0L, d.getString("device").orEmpty(),
            (d.getLong("routines") ?: 0L).toInt(), (d.getLong("chats") ?: 0L).toInt(),
        )
    }

    suspend fun loadBackup(): org.json.JSONObject? {
        val u = uid ?: return null
        val blob = backupRef(u).get().await().getBlob("data") ?: return null
        return org.json.JSONObject(com.lume.launcher.data.Backup.gunzip(blob.toBytes()))
    }

    /** Guarda o que a pessoa mais usa, para a IA conhecer a rotina dela. */
    suspend fun saveAppUsage(today: List<Pair<String, Long>>, todayTotalMin: Long, weekTotalMin: Long) {
        val u = uid ?: return
        db.collection("users").document(u).collection("insights").document("apps").set(
            mapOf(
                "today" to today.take(8).map { mapOf("app" to it.first, "minutes" to it.second / 60_000) },
                "todayMinutes" to todayTotalMin,
                "weekMinutes" to weekTotalMin,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }
}
