package io.github.andreadp271.castelsafe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Area amministrazione del server CastelSafe: le stesse API della pagina admin.html. */
object Admin {
    /** Il token non vale più: serve rifare l'accesso. */
    class NonAutorizzato : IOException("Sessione admin scaduta")

    private suspend fun call(method: String, path: String, body: JsonObject? = null, conToken: Boolean = true): JsonObject =
        withContext(Dispatchers.IO) {
            val token = AppSettings.adminToken
            val req = Request.Builder().url(Config.API_BASE + path)
                .method(method, (body ?: if (method == "GET") null else buildJsonObject { })?.let { Api.json.encodeToString(JsonObject.serializer(), it).toRequestBody("application/json".toMediaType()) })
                .apply { if (conToken && token.isNotEmpty()) header("Authorization", "Bearer $token") }
                .build()
            Api.client.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                val obj = runCatching { Api.json.parseToJsonElement(text).let { e -> if (e is JsonArray) buildJsonObject { put("lista", e) } else e.jsonObject } }.getOrNull()
                if (r.code == 401 && conToken) { AppSettings.adminToken = ""; throw NonAutorizzato() }
                if (!r.isSuccessful) throw IOException(runCatching { obj?.get("detail")?.jsonPrimitive?.contentOrNull }.getOrNull() ?: "Il server ha risposto ${r.code}")
                obj ?: throw IOException("Risposta non valida")
            }
        }

    suspend fun login(utente: String, password: String) {
        val r = call("POST", "/api/admin/login", buildJsonObject { put("username", utente.trim()); put("password", password) }, conToken = false)
        AppSettings.adminToken = r["token"]?.jsonPrimitive?.contentOrNull ?: throw IOException("Risposta non valida")
    }

    suspend fun logout() {
        runCatching { call("POST", "/api/admin/logout") }
        AppSettings.adminToken = ""
    }

    /** Iscritti alle notifiche push. */
    suspend fun iscritti(): Int = call("GET", "/api/admin/subscriptions/count")["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0

    /** Invia una notifica a tutti gli iscritti; restituisce la risposta del server (sent, failed, stale_removed, total). */
    suspend fun invia(titolo: String, testo: String, tag: String): JsonObject =
        call("POST", "/api/send-notification", buildJsonObject { put("title", titolo); put("body", testo); put("tag", tag.ifBlank { "admin-manuale" }) })

    /** Gli avvisi di chiusura (feature GeoJSON complete, geometria compresa). */
    suspend fun chiusure(): List<JsonElement> {
        val r = call("GET", "/api/closures")
        return ((r["features"] ?: r["lista"]) as? JsonArray)?.toList() ?: emptyList()
    }

    /** Il server accetta solo la raccolta intera: sostituisce tutti gli avvisi. */
    suspend fun salvaChiusure(f: List<JsonElement>) {
        call("POST", "/api/closures", buildJsonObject { put("type", "FeatureCollection"); put("features", JsonArray(f)) })
    }

    suspend fun salute(): JsonObject = call("GET", "/api/monitor/health")
    suspend fun statoMonitor(): JsonObject = call("GET", "/api/monitor/stato")
    suspend fun sensori(): JsonObject = call("GET", "/api/debug/stato-sensori")
    suspend fun statistiche(giorni: Int = 30): JsonObject = call("GET", "/api/admin/analytics?days=$giorni")
    /** Stato del Raspberry (batteria X728, rete, sistema) e storico della tensione delle ultime [ore] ore. */
    suspend fun raspi(ore: Int): JsonObject = call("GET", "/api/admin/raspi?ore=$ore")
}
