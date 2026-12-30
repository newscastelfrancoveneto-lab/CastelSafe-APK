package io.github.andreadp271.castelsafe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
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

/** Accesso nativo al portale gestione emergenze (COC e squadre): stesso server e stesse API della pagina web. */
object Emergenze {
    /** La sessione è scaduta o il token non vale più: serve rifare l'accesso. */
    class NonAutorizzato : IOException("Sessione scaduta")

    /** Con che cosa si entra nel COC: l'account con la funzione COC o il super admin. Vuoto = non si entra. */
    val tokenCoc: String get() = AppSettings.utente?.takeIf { it.coc }?.token ?: AppSettings.adminToken

    private fun token(coc: Boolean) = if (coc) tokenCoc else AppSettings.squadraToken

    private suspend fun rifiutato(token: String) = when (token) {
        AppSettings.squadraToken -> AppSettings.squadraToken = ""
        AppSettings.utente?.token -> Account.aggiorna() // decide il server degli account: funzione tolta, blocco o sessione scaduta
        else -> {} // super admin: la sua sessione la gestisce l'area Admin
    }

    private suspend fun call(method: String, path: String, body: JsonObject? = null, token: String = tokenCoc): JsonObject =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(Config.SQUADRE_API + path)
                .method(method, body?.let { Api.json.encodeToString(JsonObject.serializer(), it).toRequestBody("application/json".toMediaType()) }
                    ?: if (method == "GET") null else "{}".toRequestBody("application/json".toMediaType()))
                .apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }
                .build()
            Api.client.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                // un elenco (emergenze passate) arriva incartato in {"lista": [...]}
                val obj = runCatching { Api.json.parseToJsonElement(text).let { e -> if (e is JsonArray) buildJsonObject { put("lista", e) } else e.jsonObject } }.getOrNull()
                if (r.code == 401 && path != "login") { rifiutato(token); throw NonAutorizzato() }
                if (r.code == 403 && token == AppSettings.utente?.token) Account.aggiorna()
                if (!r.isSuccessful) throw IOException(obj?.get("errore")?.jsonPrimitive?.contentOrNull ?: "Il server ha risposto ${r.code}")
                obj ?: throw IOException("Risposta non valida")
            }
        }

    /** Entra come squadra (codice a 6 caratteri, scritto o letto dal QR). */
    suspend fun loginSquadra(codice: String) {
        AppSettings.squadraToken = call("POST", "login", buildJsonObject { put("codice", codice.trim()) }, token = "")["token"]!!.jsonPrimitive.content
    }

    suspend fun stato(coc: Boolean): JsonObject = call("GET", "stato", token = token(coc))

    /** Chiude la sessione della squadra. */
    suspend fun logoutSquadra() {
        runCatching { call("POST", "logout", token = AppSettings.squadraToken) }
        AppSettings.squadraToken = ""
    }

    /** Costruisce il corpo JSON: stringhe, numeri, booleani, elenchi di testi (o JsonObject già pronti) e null. */
    fun corpo(vararg campi: Pair<String, Any?>): JsonObject = buildJsonObject {
        campi.forEach { (k, v) ->
            when (v) {
                null -> put(k, JsonNull)
                is String -> put(k, v)
                is Number -> put(k, v)
                is Boolean -> put(k, v)
                is JsonObject -> put(k, v)
                is List<*> -> put(k, JsonArray(v.map { if (it is JsonObject) it else JsonPrimitive(it.toString()) }))
                else -> error("tipo non gestito: $k")
            }
        }
    }

    /** Messaggio ricevuto (solo squadra). */
    suspend fun letto(messaggioId: String) { call("POST", "messaggi/$messaggioId/letto", token = AppSettings.squadraToken) }

    /** Richiesta al COC (solo squadra): rinforzi, materiale, sanitario, rientro, altro. */
    suspend fun richiesta(tipo: String, testo: String) { call("POST", "richieste", corpo("tipo" to tipo, "testo" to testo), AppSettings.squadraToken) }

    /** Aggiornamento parziale della propria squadra (solo squadra). */
    suspend fun miaSquadra(vararg campi: Pair<String, Any?>) { call("PUT", "mia-squadra", corpo(*campi), AppSettings.squadraToken) }

    suspend fun posizione(lat: Double, lon: Double, acc: Int) { call("POST", "posizione", corpo("lat" to lat, "lon" to lon, "acc" to acc), AppSettings.squadraToken) }
    suspend fun posizioneOff() { call("DELETE", "posizione", token = AppSettings.squadraToken) }

    /** Inizio/fine servizio: [nome] "*" = tutta la squadra; [sid] serve solo al COC. */
    suspend fun presenza(coc: Boolean, sid: String, nome: String, entra: Boolean) {
        call("POST", "presenze", corpo("sid" to sid, "nome" to nome, "azione" to if (entra) "entra" else "esce"), token(coc))
    }

    // --- solo COC ---
    suspend fun squadra(id: String?, vararg campi: Pair<String, Any?>) { call(if (id == null) "POST" else "PUT", if (id == null) "squadre" else "squadre/$id", corpo(*campi)) }
    suspend fun squadraNuova(vararg campi: Pair<String, Any?>): JsonObject = call("POST", "squadre", corpo(*campi))
    /** Una squadra non si elimina: si archivia (esce da liste e mappa, il codice non vale più) e si può ripristinare. */
    suspend fun squadraArchivia(id: String) { call("POST", "squadre/$id/archivia") }
    suspend fun squadraRipristina(id: String) { call("POST", "squadre/$id/ripristina") }
    suspend fun nuovoCodice(id: String) { call("POST", "squadre/$id/nuovo-codice") }
    suspend fun postazione(id: String?, vararg campi: Pair<String, Any?>) { call(if (id == null) "POST" else "PUT", if (id == null) "postazioni" else "postazioni/$id", corpo(*campi)) }
    suspend fun postazioneElimina(id: String) { call("DELETE", "postazioni/$id") }
    // emergenze dei cittadini: le inserisce e le gestisce solo il COC
    suspend fun segnalazioneNuova(vararg campi: Pair<String, Any?>) { call("POST", "segnalazioni", corpo(*campi)) }
    suspend fun segnalazione(id: String, vararg campi: Pair<String, Any?>) { call("PUT", "segnalazioni/$id", corpo(*campi)) }
    /** Chiude l'emergenza; [affidata] = forza dell'ordine a cui è passata ("" = risolta da noi). Le squadre lì tornano alla sede COC. */
    suspend fun segnalazioneChiudi(id: String, affidata: String = "") { call("PUT", "segnalazioni/$id", corpo("stato" to "risolta", "affidata" to affidata)) }
    suspend fun segnalazioneElimina(id: String) { call("DELETE", "segnalazioni/$id") }
    /** La squadra ha concluso («Rientriamo»): il COC decide dove mandarla ("coc", una postazione o un'emergenza). */
    suspend fun rientro(richiestaId: String, dest: String) { call("PUT", "richieste/$richiestaId", corpo("dest" to dest)) }
    suspend fun messaggio(a: String?, testo: String) { call("POST", "messaggi", corpo("a" to a, "testo" to testo)) }
    suspend fun gestita(richiestaId: String) { call("PUT", "richieste/$richiestaId", corpo()) }
    suspend fun esito(richiestaId: String, conferma: Boolean) { call("PUT", "richieste/$richiestaId", corpo("esito" to if (conferma) "confermata" else "rifiutata")) }
    suspend fun coc(vararg campi: Pair<String, Any?>) { call("PUT", "coc", corpo(*campi)) }
    suspend fun concludiEvento() { call("POST", "evento/concludi", corpo("conferma" to "CONCLUDI")) }
    suspend fun apriEvento(nome: String) { call("POST", "evento/apri", corpo("nome" to nome)) }
    suspend fun eventiPassati(): JsonObject = call("GET", "eventi")
    suspend fun eventoPassato(file: String): JsonObject = call("GET", "eventi/$file")

    /** Indirizzo del punto ("via Roma 3, Castelfranco Veneto") da OpenStreetMap; vuoto se non si trova o non c'è rete. */
    suspend fun indirizzoOsm(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&accept-language=it&lat=$lat&lon=$lon").build()
            Api.client.newCall(req).execute().use { r ->
                val a = Api.json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject["address"] as? JsonObject ?: return@use ""
                fun v(k: String) = a[k]?.jsonPrimitive?.contentOrNull.orEmpty()
                val via = listOf(v("road").ifEmpty { v("pedestrian") }.ifEmpty { v("square") }, v("house_number")).filter { it.isNotEmpty() }.joinToString(" ")
                listOf(via, v("city").ifEmpty { v("town") }.ifEmpty { v("village") }).filter { it.isNotEmpty() }.joinToString(", ")
            }
        }.getOrDefault("")
    }

    val statiNomi = mapOf("disponibile" to "Disponibile", "impegnata" to "In intervento", "trasferimento" to "In trasferimento", "fuori" to "Fuori servizio")
    val statiColori = mapOf("disponibile" to 0xFF16A34A, "impegnata" to 0xFFEA580C, "trasferimento" to 0xFF2563EB, "fuori" to 0xFF94A3B8)
    val richiesteNomi = mapOf("rinforzi" to "Servono rinforzi", "materiale" to "Serve materiale", "sanitario" to "Serve un sanitario", "rientro" to "Rientriamo", "altro" to "Messaggio")
}
