package io.github.andreadp271.castelsafe.data

import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Account personale: le [funzioni] le attiva il super admin, e a farle rispettare è il server. */
data class Utente(val token: String, val email: String, val nome: String, val funzioni: Set<String>) {
    val coc get() = "coc" in funzioni
    val chiusure get() = "chiusure" in funzioni
    val messaggi get() = "messaggi" in funzioni
    /** Controlla le segnalazioni dei cittadini. */
    val segnalazioni get() = "segnalazioni" in funzioni
    /** Può inviarne: attiva di default, il super admin può toglierla. */
    val segnala get() = "segnala" in funzioni

    fun json(): String = buildJsonObject {
        put("token", token); put("email", email); put("nome", nome); put("funzioni", JsonArray(funzioni.map { JsonPrimitive(it) }))
    }.toString()

    companion object {
        fun da(o: JsonObject, token: String) = Utente(
            token, o["email"]?.jsonPrimitive?.contentOrNull.orEmpty(), o["nome"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            (o["funzioni"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }.toSet(),
        )

        /** Quello salvato sul telefono; null se manca o non si legge. */
        fun da(salvato: String?): Utente? = runCatching {
            Api.json.parseToJsonElement(salvato!!).jsonObject.let { da(it, it["token"]!!.jsonPrimitive.content) }
        }.getOrNull()
    }
}

/** Accesso unico (mail e password, oppure super admin) e gestione del proprio account. */
object Account {
    /** Codice arrivato dal pulsante della mail, finché la pagina di accesso non lo legge. */
    val codiceMail = MutableStateFlow<String?>(null)

    /** Chiusure, messaggi e segnalazioni, se il super admin li ha attivati su questo account. */
    val gestione = Gestione { m, p, b -> chiama(m, p, b) }

    private suspend fun chiama(m: String, p: String, b: JsonObject? = null): JsonObject {
        val t = AppSettings.utente?.token.orEmpty()
        return try { chiamaServer(m, p, b, t) } catch (e: TokenRifiutato) { if (AppSettings.utente?.token == t) AppSettings.utente = null; throw e }
    }

    suspend fun segnala(tipo: String, testo: String, indirizzo: String, lat: Double, lon: Double, telefono: String, jpeg: ByteArray?) {
        chiama("POST", "/api/segnalazioni", buildJsonObject { put("tipo", tipo); put("testo", testo); put("indirizzo", indirizzo); put("lat", lat); put("lon", lon); put("telefono", telefono); foto(jpeg) })
    }

    /** Chat con chi controlla la propria segnalazione; leggerla segna i messaggi come letti. */
    suspend fun chat(id: String): JsonObject = chiama("GET", "/api/segnalazioni/$id/chat")
    /** La foto solo se la segnalazione non ne ha già una. */
    suspend fun scrivi(id: String, testo: String, jpeg: ByteArray?) { chiama("POST", "/api/segnalazioni/$id/chat", buildJsonObject { put("testo", testo); foto(jpeg) }) }
    suspend fun chatNuove(): List<JsonObject> = chiama("GET", "/api/segnalazioni/chat-nuove").lista()

    private fun JsonObjectBuilder.foto(jpeg: ByteArray?) { jpeg?.let { put("foto", Base64.encodeToString(it, Base64.NO_WRAP)) } }

    /** Le proprie segnalazioni, con lo stato. */
    suspend fun mieSegnalazioni(): List<JsonObject> = chiama("GET", "/api/segnalazioni/mie").lista()

    private fun corpo(vararg campi: Pair<String, String>) = buildJsonObject { campi.forEach { (k, v) -> put(k, v) } }

    /** Entra nell'account oppure, con il nome utente dell'amministratore, come super admin: lo decide il server. True = super admin. */
    suspend fun entra(utente: String, password: String): Boolean =
        salva(chiamaServer("POST", "/api/utenti/login", corpo("utente" to utente.trim(), "password" to password)))

    private fun salva(r: JsonObject): Boolean {
        val token = r["token"]!!.jsonPrimitive.content
        val admin = r["tipo"]?.jsonPrimitive?.contentOrNull == "admin"
        if (admin) AppSettings.adminToken = token else AppSettings.utente = Utente.da(r["utente"]!!.jsonObject, token)
        return admin
    }

    /** Fa spedire il codice; restituisce la richiesta a cui è legato. */
    suspend fun chiediCodice(email: String): String =
        chiamaServer("POST", "/api/utenti/codice", corpo("email" to email.trim()))["richiesta"]!!.jsonPrimitive.content

    /** Con il codice ricevuto: crea l'account ([nome] vuoto = resta com'è) o cambia la password dimenticata, ed entra. */
    suspend fun impostaPassword(richiesta: String, codice: String, password: String, nome: String) {
        salva(chiamaServer("POST", "/api/utenti/password", corpo("richiesta" to richiesta, "codice" to codice, "password" to password, "nome" to nome)))
    }

    /** Rilegge nome e funzioni. Senza rete resta quello salvato; se la sessione non vale più, si esce. */
    suspend fun aggiorna() {
        val t = AppSettings.utente?.token ?: return
        val nuovo = try { Utente.da(chiamaServer("GET", "/api/utenti/me", token = t), t) } catch (_: TokenRifiutato) { null } catch (_: java.io.IOException) { return }
        if (AppSettings.utente?.token == t) AppSettings.utente = nuovo
    }

    suspend fun cambiaNome(nome: String) = conToken { AppSettings.utente = Utente.da(chiamaServer("PUT", "/api/utenti/me", corpo("nome" to nome), it), it) }

    suspend fun esci() {
        runCatching { conToken { chiamaServer("POST", "/api/utenti/logout", token = it) } }
        AppSettings.utente = null
    }

    suspend fun cancella() = conToken { chiamaServer("DELETE", "/api/utenti/me", token = it); AppSettings.utente = null }

    private suspend fun conToken(blocco: suspend (String) -> Unit) {
        val t = AppSettings.utente?.token ?: return
        try { blocco(t) } catch (e: TokenRifiutato) { AppSettings.utente = null; throw e }
    }
}
