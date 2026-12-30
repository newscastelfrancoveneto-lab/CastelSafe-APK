package io.github.andreadp271.castelsafe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Il server non riconosce il token inviato. */
class TokenRifiutato : IOException("Sessione scaduta")

/** Chiamata alle API del server principale; un elenco arriva incartato in {"lista": [...]}. */
internal suspend fun chiamaServer(method: String, path: String, body: JsonObject? = null, token: String = ""): JsonObject =
    withContext(Dispatchers.IO) {
        val req = Request.Builder().url(Config.API_BASE + path)
            .method(method, (body ?: if (method == "GET") null else buildJsonObject { })?.let { Api.json.encodeToString(JsonObject.serializer(), it).toRequestBody("application/json".toMediaType()) })
            .apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }
            .build()
        Api.client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val obj = runCatching { Api.json.parseToJsonElement(text).let { e -> if (e is JsonArray) buildJsonObject { put("lista", e) } else e.jsonObject } }.getOrNull()
            if (r.code == 401 && token.isNotEmpty()) throw TokenRifiutato()
            val detail = runCatching { obj?.get("detail")?.jsonPrimitive?.contentOrNull }.getOrNull()
            if (r.code == 404 && detail == "Not Found") throw IOException("Il server non ha ancora questa funzione")
            if (!r.isSuccessful) throw IOException(detail ?: "Il server ha risposto ${r.code}")
            obj ?: throw IOException("Risposta non valida")
        }
    }

internal fun JsonObject.lista(): List<JsonObject> = (this["lista"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

/** Chiusure, messaggi a tutti e segnalazioni dei cittadini: li gestiscono il super admin ([Admin.gestione]) e gli account con la funzione ([Account.gestione]). */
class Gestione(private val call: suspend (String, String, JsonObject?) -> JsonObject) {
    /** Iscritti alle notifiche dal sito. L'app Android non si iscrive: legge da sola il registro del server. */
    suspend fun iscritti(): Int = call("GET", "/api/admin/subscriptions/count", null)["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0

    /** Invia una notifica a tutti; restituisce la risposta del server (sent, failed, stale_removed, total). */
    suspend fun invia(titolo: String, testo: String, tag: String): JsonObject =
        call("POST", "/api/send-notification", buildJsonObject { put("title", titolo); put("body", testo); put("tag", tag.ifBlank { "admin-manuale" }) })

    /** Gli avvisi di chiusura (feature GeoJSON complete, geometria compresa). */
    suspend fun chiusure(): List<JsonObject> {
        val r = call("GET", "/api/closures", null)
        return ((r["features"] ?: r["lista"]) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    }

    /** Salva un solo avviso. [prima] è quello che si stava modificando (null = nuovo): se intanto è cambiato, il server rifiuta. */
    suspend fun salvaChiusura(f: JsonObject, prima: JsonObject?) { call("PUT", "/api/closures/${prop(f, "id")}", buildJsonObject { put("feature", f); put("base", prima?.let { prop(it, "updatedAt") }) }) }
    suspend fun eliminaChiusura(f: JsonObject) { call("DELETE", "/api/closures/${prop(f, "id")}", buildJsonObject { put("base", prop(f, "updatedAt")) }) }

    suspend fun segnalazioni(): List<JsonObject> = call("GET", "/api/segnalazioni/gestione", null).lista()

    /** Chat con chi ha inviato la segnalazione; leggerla segna i messaggi come letti per tutti quelli che gestiscono. */
    suspend fun chat(id: String): JsonObject = call("GET", "/api/segnalazioni/gestione/$id/chat", null)
    suspend fun scrivi(id: String, testo: String) { call("POST", "/api/segnalazioni/gestione/$id/chat", buildJsonObject { put("testo", testo) }) }
    suspend fun chatNuove(): List<JsonObject> = call("GET", "/api/segnalazioni/gestione/chat-nuove", null).lista()

    /** La foto (JPEG) allegata a una segnalazione. */
    suspend fun foto(id: String): ByteArray = android.util.Base64.decode(call("GET", "/api/segnalazioni/$id/foto", null)["jpeg"]!!.jsonPrimitive.content, android.util.Base64.DEFAULT)

    /** [da] è lo stato che si vedeva: se intanto un'altra persona l'ha cambiato, il server rifiuta. [testo] null = resta com'è. */
    suspend fun segnalazione(id: String, stato: String, da: String, testo: String? = null) {
        call("PUT", "/api/segnalazioni/$id", buildJsonObject { put("stato", stato); put("da", da); put("testo", testo) })
    }

    private fun prop(f: JsonObject, k: String) = ((f["properties"] as? JsonObject)?.get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()
}

/** Area amministrazione del server CastelSafe: le stesse API della pagina admin.html. */
object Admin {
    /** Il token non vale più: serve rifare l'accesso. */
    class NonAutorizzato : IOException("Sessione admin scaduta")

    private suspend fun call(method: String, path: String, body: JsonObject? = null, conToken: Boolean = true): JsonObject =
        try { chiamaServer(method, path, body, if (conToken) AppSettings.adminToken else "") }
        catch (_: TokenRifiutato) { AppSettings.adminToken = ""; throw NonAutorizzato() }

    suspend fun logout() {
        runCatching { call("POST", "/api/admin/logout") }
        AppSettings.adminToken = ""
    }

    /** Chiusure, messaggi e segnalazioni come super admin. */
    val gestione = Gestione { m, p, b -> call(m, p, b) }

    suspend fun salute(): JsonObject = call("GET", "/api/monitor/health")
    suspend fun statoMonitor(): JsonObject = call("GET", "/api/monitor/stato")
    suspend fun sensori(): JsonObject = call("GET", "/api/debug/stato-sensori")
    suspend fun statistiche(giorni: Int = 30): JsonObject = call("GET", "/api/admin/analytics?days=$giorni")
    /** Stato del Raspberry (batteria X728, rete, sistema) e storico della tensione delle ultime [ore] ore. */
    suspend fun raspi(ore: Int): JsonObject = call("GET", "/api/admin/raspi?ore=$ore")

    /** Account personali, funzioni attivabili e registro delle modifiche. */
    suspend fun utenti(): JsonObject = call("GET", "/api/admin/utenti")
    suspend fun utenteFunzioni(id: String, funzioni: List<String>) { call("PUT", "/api/admin/utenti/$id", buildJsonObject { put("funzioni", JsonArray(funzioni.map { JsonPrimitive(it) })) }) }
    suspend fun utenteBlocco(id: String, bloccato: Boolean) { call("PUT", "/api/admin/utenti/$id", buildJsonObject { put("bloccato", bloccato) }) }
    suspend fun utenteElimina(id: String) { call("DELETE", "/api/admin/utenti/$id") }
}
