package io.github.andreadp271.castelsafe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Accesso nativo al portale gestione emergenze (COC e squadre): stesso server e stesse API della pagina web. */
object Emergenze {
    /** La sessione è scaduta o il token non vale più: serve rifare l'accesso. */
    class NonAutorizzato : IOException("Sessione scaduta")

    private suspend fun call(method: String, path: String, body: JsonObject? = null, token: String = AppSettings.emergenzeToken): JsonObject =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(Config.SQUADRE_API + path)
                .method(method, body?.let { Api.json.encodeToString(JsonObject.serializer(), it).toRequestBody("application/json".toMediaType()) }
                    ?: if (method == "GET") null else "{}".toRequestBody("application/json".toMediaType()))
                .apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }
                .build()
            Api.client.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                val obj = runCatching { Api.json.parseToJsonElement(text).jsonObject }.getOrNull()
                if (r.code == 401 && path != "login") { AppSettings.emergenzeToken = ""; throw NonAutorizzato() }
                if (!r.isSuccessful) throw IOException(obj?.get("errore")?.jsonPrimitive?.contentOrNull ?: "Il server ha risposto ${r.code}")
                obj ?: throw IOException("Risposta non valida")
            }
        }

    /** Entra come COC (password) o come squadra (codice a 6 caratteri). Salva il token. */
    suspend fun login(coc: Boolean, segreto: String) {
        val r = call("POST", "login", buildJsonObject { put(if (coc) "password" else "codice", segreto.trim()) }, token = "")
        AppSettings.emergenzeToken = r["token"]!!.jsonPrimitive.content
    }

    suspend fun stato(): JsonObject = call("GET", "stato")

    suspend fun logout() {
        runCatching { call("POST", "logout") }
        AppSettings.emergenzeToken = ""
    }

    /** Messaggio ricevuto (solo squadra). */
    suspend fun letto(messaggioId: String) { call("POST", "messaggi/$messaggioId/letto") }

    /** Richiesta al COC (solo squadra): rinforzi, materiale, sanitario, rientro, altro. */
    suspend fun richiesta(tipo: String, testo: String) {
        call("POST", "richieste", buildJsonObject { put("tipo", tipo); put("testo", testo) })
    }

    /** La squadra sostituisce i propri dati con quelli della scheda (persone, mezzi e attrezzi compresi). */
    suspend fun importaScheda(sc: SchedaRegione.Scheda) {
        call("PUT", "mia-squadra", buildJsonObject {
            put("provenienza", sc.provenienza); put("capo", sc.capo); put("telefono", sc.telefono)
            put("membri", JsonArray(sc.membri.map(::JsonPrimitive)))
            put("mezzi", JsonArray(sc.mezzi.map(::JsonPrimitive)))
            put("attrezzi", JsonArray(sc.attrezzi.map(::JsonPrimitive)))
        })
    }

    val statiNomi = mapOf("disponibile" to "Disponibile", "impegnata" to "In intervento", "trasferimento" to "In trasferimento", "fuori" to "Fuori servizio")
    val richiesteNomi = mapOf("rinforzi" to "Servono rinforzi", "materiale" to "Serve materiale", "sanitario" to "Serve un sanitario", "rientro" to "Rientriamo", "altro" to "Messaggio")
}
