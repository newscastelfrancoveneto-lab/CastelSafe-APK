package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import io.github.andreadp271.castelsafe.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---- lettura dei JSON del server ----
internal fun JsonObject.s(k: String) = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty()
internal fun JsonObject.n(k: String) = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.longOrNull
internal fun JsonObject.d(k: String) = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.doubleOrNull
internal fun JsonObject.list(k: String): List<JsonObject> = (this[k] as? JsonArray)?.map { it.jsonObject }.orEmpty()
internal fun JsonObject.strs(k: String): List<String> = (this[k] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
internal fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject

/** Nome come va mostrato: senza spazi in eccesso, anche dentro le parentesi ("( 154908)" → "(154908)"). */
internal fun JsonObject.nome() = s("nome").replace(Regex("""\(\s+"""), "(").replace(Regex("""\s+\)"""), ")").trim()

internal fun adesso() = System.currentTimeMillis() / 1000
private val fOra = SimpleDateFormat("HH:mm", Locale.ITALY)
private val fData = SimpleDateFormat("dd/MM HH:mm", Locale.ITALY)
internal fun ora(t: Long): String = Date(t * 1000).let { if (fData.format(it).take(5) == fData.format(Date()).take(5)) fOra.format(it) else fData.format(it) }
internal fun fa(t: Long): String { val m = (adesso() - t) / 60; return if (m < 1) "adesso" else if (m < 60) "$m min fa" else "${m / 60} h ${m % 60} min fa" }
internal fun durata(sec: Long) = "${sec / 3600}h ${"%02d".format(sec / 60 % 60)}m"
internal fun giorno(t: Long): String {
    val g = ((Date().time / 86_400_000) - (t * 1000 / 86_400_000)).toInt()
    return when (g) { 0 -> "Oggi"; 1 -> "Ieri"; else -> SimpleDateFormat("EEEE d MMMM", Locale.ITALY).format(Date(t * 1000)) }
}

internal const val SILENZIO = 30 * 60
internal fun JsonObject.silente() = n("aggiornata")?.let { s("stato") != "fuori" && adesso() - it > SILENZIO } == true

internal fun colore(hex: String) = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF1565C0))
internal fun statoColore(stato: String) = Color(Emergenze.statiColori[stato] ?: 0xFF16A34A)
internal fun JsonObject.stato() = s("stato").ifEmpty { "disponibile" }

/** Stato condiviso delle schermate: i dati del server, le azioni e la finestra aperta. */
internal class Em(
    val st: JsonObject,
    /** Esegue una chiamata al server, mostra l'errore se fallisce e ricarica i dati. */
    val esegui: (suspend () -> Unit) -> Unit,
    /** Apre una finestra di dialogo; il parametro è la funzione che la chiude. */
    val mostra: (@Composable (() -> Unit) -> Unit) -> Unit,
    val avviso: (String) -> Unit,
    /** Apre la procedura guidata: true = nuova squadra (COC), false = la squadra rivede i suoi dati. */
    val wizard: (Boolean) -> Unit = {},
) {
    val coc get() = st.s("ruolo") == "coc"
    /** false = nessuna emergenza in corso (server senza il campo: si considera aperta). */
    val aperto get() = st.obj("evento")?.get("aperto")?.toString() != "false"
    val dati get() = st.obj("coc") ?: buildJsonObject { }
    val squadre get() = st.list("squadre")
    val archiviate get() = st.list("archiviate")
    val sq get() = squadre.firstOrNull() ?: buildJsonObject { }
    val richieste get() = st.list("richieste")
    val messaggi get() = st.list("messaggi")
    val presenze get() = st.list("presenze")
    fun squadra(id: String) = squadre.firstOrNull { it.s("id") == id }

    /** La sede COC è sempre la prima postazione (id "coc"): le squadre possono essere assegnate lì. */
    val postazioni: List<JsonObject> by lazy {
        listOf(buildJsonObject {
            put("id", "coc"); put("coc", true); put("nome", dati.s("sede_nome").ifBlank { "Sede COC" }); put("note", dati.s("sede_indirizzo"))
            dati.d("sede_lat")?.let { put("lat", it) }; dati.d("sede_lon")?.let { put("lon", it) }; put("colore", "#ff6600")
        }) + st.list("postazioni")
    }
    val segnalazioni get() = st.list("segnalazioni")
    /** Emergenze aperte, le più gravi per prime, poi le più recenti. */
    val segnAperte get() = segnalazioni.filter { it.s("stato") == "aperta" }
        .sortedWith(compareBy({ ORD_GRAV.indexOf(it.s("gravita")) }, { -(it.n("t") ?: 0) }))
    /** Postazione, sede COC o emergenza aperta: una squadra può avere come destinazione una qualsiasi di queste. */
    fun postazione(id: String?) = postazioni.firstOrNull { it.s("id") == id }
        ?: segnalazioni.firstOrNull { it.s("id") == id && id != null }?.comeDestinazione()
    fun nomePost(id: String?) = postazione(id)?.s("nome") ?: "senza postazione"
}

@Composable
internal fun Dot(c: Color, size: Int = 12) = Box(Modifier.size(size.dp).clip(CircleShape).background(c))

/** Finestra con un campo di testo (o più righe). */
@Composable
internal fun CampoDialog(
    titolo: String, aiuto: String = "", iniziale: String = "", multiriga: Boolean = false, tipo: KeyboardType = KeyboardType.Text,
    maiuscole: Boolean = false, ok: String = "Salva", onOk: (String) -> Unit, onChiudi: () -> Unit,
) {
    var v by remember { mutableStateOf(iniziale) }
    AlertDialog(
        onDismissRequest = onChiudi, title = { Text(titolo) },
        text = {
            OutlinedTextField(
                v, { v = it }, Modifier.fillMaxWidth(), singleLine = !multiriga, minLines = if (multiriga) 4 else 1, maxLines = if (multiriga) 10 else 1,
                supportingText = if (aiuto.isNotEmpty()) ({ Text(aiuto) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = tipo, capitalization = if (maiuscole) KeyboardCapitalization.Words else KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = { TextButton({ onOk(v.trim()); onChiudi() }) { Text(ok) } },
        dismissButton = { TextButton(onChiudi) { Text("Annulla") } },
    )
}

/** Finestra con un elenco di scelte (id, etichetta). */
@Composable
internal fun ScegliDialog(titolo: String, voci: List<Pair<String, String>>, scelto: String? = null, onScelta: (String) -> Unit, onChiudi: () -> Unit, note: Map<String, String> = emptyMap()) {
    AlertDialog(
        onDismissRequest = onChiudi, title = { Text(titolo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                voci.forEach { (id, label) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onChiudi(); onScelta(id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RadioButton(id == scelto, null)
                        Column {
                            Text(label)
                            note[id]?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onChiudi) { Text("Chiudi") } },
    )
}

@Composable
internal fun ConfermaDialog(titolo: String, testo: String, ok: String, pericolo: Boolean = false, onOk: () -> Unit, onChiudi: () -> Unit) {
    AlertDialog(
        onDismissRequest = onChiudi, title = { Text(titolo) }, text = { Text(testo) },
        confirmButton = {
            TextButton({ onOk(); onChiudi() }, colors = if (pericolo) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors()) { Text(ok) }
        },
        dismissButton = { TextButton(onChiudi) { Text("Annulla") } },
    )
}

/** Riga "etichetta  valore" compatta; se si può modificare, tutta la riga è toccabile e ha una piccola matita. */
@Composable
internal fun RigaCampo(label: String, valore: String, onModifica: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).then(if (onModifica != null) Modifier.clickable(onClick = onModifica) else Modifier).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            valore.ifBlank { "non indicato" }, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium,
            color = if (valore.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface,
        )
        if (onModifica != null) Icon(ic("modifica"), "Modifica $label", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
    }
}

@Composable
internal fun Etichetta(testo: String, c: Color) {
    Surface(color = c.copy(alpha = 0.15f), contentColor = c, shape = RoundedCornerShape(50)) {
        Text(testo, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    }
}

internal val SUGG_MEZZI = listOf("Pickup 4x4", "Furgone", "Autovettura", "Camion", "Carrello", "Modulo antincendio")
internal val SUGG_ATTREZZI = listOf("Motopompa", "Generatore", "Torre faro", "Motosega", "Sacchi di sabbia", "Pale e badili", "Radio portatile")
internal val RICH_ORDINE = listOf("rinforzi", "materiale", "sanitario", "rientro", "altro")
internal val STATI_ORDINE = listOf("disponibile", "impegnata", "trasferimento", "fuori")
internal val MSG_PRONTI = listOf("Rientrate alla sede COC", "Restate in postazione", "Chiamate la sala operativa", "Aggiornate la vostra posizione", "Fine turno: potete rientrare")
internal val COLORI = listOf("#8d021f", "#c2410c", "#ca8a04", "#15803d", "#0e8a8a", "#1d4ed8", "#7e22ce", "#78350f", "#475569")
internal val NOMI_ICONE = mapOf("casa" to "Sede", "comando" to "Comando", "tenda" to "Campo", "raccolta" to "Punto di raccolta", "mezzi" to "Mezzi", "sanitario" to "Sanitario",
    "protezione" to "Protezione civile", "attrezzi" to "Officina", "radio" to "Radio", "acqua" to "Idraulico", "ristoro" to "Ristoro", "fuoco" to "Antincendio",
    "energia" to "Energia", "cantiere" to "Transenna", "pericolo" to "Pericolo", "parcheggio" to "Parcheggio")

/** Nome del campo di una squadra, per le finestre di modifica. */
internal val CAMPI_SQ = mapOf("nome" to "Nome squadra", "codice_id" to "Codice identificativo", "tipologia" to "Tipologia associazione", "provenienza" to "Provenienza (comune)", "capo" to "Caposquadra", "telefono" to "Telefono del caposquadra",
    "membri" to "Persone", "mezzi" to "Mezzi", "attrezzi" to "Attrezzi")
internal val LISTE_SQ = setOf("membri", "mezzi", "attrezzi")

/** Valore di un campo della squadra come si mostra nelle righe. */
internal fun JsonObject.campo(k: String): String =
    if (k in LISTE_SQ) strs(k).let { l -> if (k == "membri" && l.isNotEmpty()) "${l.size} · " + l.joinToString(", ") else l.joinToString(", ") } else s(k)

/** Modifica di un campo di una squadra (per il ruolo squadra, la propria). */
internal fun Em.modificaCampo(s: JsonObject, k: String) {
    val lista = k in LISTE_SQ
    val iniziale = if (lista) s.strs(k).joinToString("\n") else s.s(k)
    mostra { chiudi ->
        CampoDialog(
            CAMPI_SQ[k] ?: k, if (lista) "Uno per riga." else "", iniziale, multiriga = lista, tipo = if (k == "telefono") KeyboardType.Phone else KeyboardType.Text,
            maiuscole = k in setOf("nome", "capo", "provenienza", "membri"),
            onOk = { t ->
                val v: Any = if (lista) t.lines().map { it.trim() }.filter { it.isNotEmpty() } else t
                esegui { if (coc) Emergenze.squadra(s.s("id"), k to v) else Emergenze.miaSquadra(k to v) }
            },
            onChiudi = chiudi,
        )
    }
}

internal fun Em.cambiaStato(s: JsonObject) = mostra { chiudi ->
    ScegliDialog("Stato della squadra", STATI_ORDINE.map { it to (Emergenze.statiNomi[it] ?: it) }, s.s("stato"),
        { v -> esegui { if (coc) Emergenze.squadra(s.s("id"), "stato" to v) else Emergenze.miaSquadra("stato" to v) } }, chiudi)
}

internal fun Em.cambiaPostazione(s: JsonObject) {
    if (s.stato() == "fuori") return avviso("La squadra è fuori servizio: non può essere assegnata a una postazione.")
    cambiaPostazioneDialog(s)
}

private fun Em.cambiaPostazioneDialog(s: JsonObject) = mostra { chiudi ->
    ScegliDialog("Postazione", listOf("" to "Senza postazione") + postazioni.map { it.s("id") to it.s("nome") } + segnAperte.map { it.s("id") to "${gcol(it.s("gravita")).nome} · ${it.segnNome()}" }, s.s("postazione_id"),
        { v ->
            if (coc) esegui { Emergenze.squadra(s.s("id"), "postazione_id" to v.ifEmpty { null }) }
            else if (v != s.s("postazione_id")) mostra { c2 -> // la squadra non si sposta da sola: chiede al COC, con il motivo
                CampoDialog("Cambio postazione", "Verso: ${if (v.isEmpty()) "nessuna postazione" else nomePost(v)}. Scrivi il motivo: il COC conferma o rifiuta.",
                    multiriga = true, ok = "Invia al COC",
                    onOk = { t -> esegui { Emergenze.miaSquadra("postazione_id" to v.ifEmpty { null }, "motivo" to t) } }, onChiudi = c2)
            }
        }, chiudi,
        postazioni.associate { it.s("id") to it.s("note") } + segnAperte.associate { it.s("id") to "Emergenza" })
}

/** Titolo di una richiesta: il cambio postazione dice anche dove. */
internal fun Em.richLabel(r: JsonObject): String =
    if (r.s("tipo") == "postazione") "Cambio postazione → ${nomePost(r.s("dest"))}" else Emergenze.richiesteNomi[r.s("tipo")] ?: r.s("tipo")

/** Presenze (inizio/fine servizio) di una squadra. */
@Composable
internal fun PresenzeBox(em: Em, s: JsonObject) {
    val membri = s.strs("membri")
    if (membri.isEmpty()) return
    val sid = s.s("id")
    val pr = em.presenze.filter { it.s("sid") == sid }
    fun aperta(n: String) = pr.firstOrNull { it.s("nome") == n && it["uscita"].let { u -> u == null || u is JsonNull } }
    fun totale(n: String) = pr.filter { it.s("nome") == n }.sumOf { (it.n("uscita") ?: adesso()) - (it.n("entrata") ?: 0) }
    val dentro = membri.count { aperta(it) != null }
    Column(Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Presenze", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold); Muted("$dentro su ${membri.size} in servizio") }
            if (dentro < membri.size) TextButton({ em.esegui { Emergenze.presenza(em.coc, sid, "*", true) } }) { Text("Tutti dentro") }
            else TextButton({ em.esegui { Emergenze.presenza(em.coc, sid, "*", false) } }) { Text("Fine per tutti") }
        }
        membri.forEach { n ->
            val a = aperta(n); val t = totale(n)
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dot(if (a != null) Color(0xFF16A34A) else MaterialTheme.colorScheme.outlineVariant, 10)
                Column(Modifier.weight(1f)) {
                    Text(n, style = MaterialTheme.typography.bodyMedium)
                    Muted((if (a != null) "dalle ${ora(a.n("entrata") ?: 0)}" else "non in servizio") + if (t > 0) " · totale ${durata(t)}" else "")
                }
                if (a != null) TextButton({ em.esegui { Emergenze.presenza(em.coc, sid, n, false) } }) { Text("Fine") }
                else TextButton({ em.esegui { Emergenze.presenza(em.coc, sid, n, true) } }) { Text("Inizio") }
            }
        }
    }
}

/** Richiesta della squadra al COC, con testo facoltativo. */
internal fun Em.chiedi(tipo: String) = mostra { chiudi ->
    CampoDialog(Emergenze.richiesteNomi[tipo] ?: tipo, "Aggiungi un dettaglio, se serve (facoltativo).", multiriga = true, ok = "Invia al COC",
        onOk = { t -> esegui { Emergenze.richiesta(tipo, t) } }, onChiudi = chiudi)
}

/** Icona a tratto del gestionale web per chiave (vedi [ICONE_EM]); le chiavi sconosciute diventano "casa", come sul web. */
@Composable
internal fun ic(k: String): Painter = painterResource(ICONE_EM[k] ?: R.drawable.em_casa)

/** Cerchio pieno del suo colore con l'icona bianca, come `.ico` della pagina web (scura se il colore è chiaro, es. tema scuro). */
@Composable
internal fun IconaTonda(icona: Painter, c: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
        Icon(icona, null, Modifier.size(size * 0.52f), tint = if (c.luminance() > 0.6f) Color(0xFF1E1E1E) else Color.White)
    }
}

/** Sede COC: triangolo blu su cerchio arancio, il simbolo della Protezione Civile di CastelSafe. */
@Composable
internal fun BadgeSedeCoc(size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Color(0xFFFF6600)), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Image(painterResource(R.drawable.em_sede_coc), "Sede COC", Modifier.size(size * 0.55f))
    }
}

/** Icona di una postazione: la sua icona nel suo colore, o il simbolo della sede COC. */
@Composable
internal fun IconaPost(p: JsonObject, size: Dp = 40.dp) {
    if (p.s("id") == "coc") BadgeSedeCoc(size) else IconaTonda(ic(p.s("icona")), colore(p.s("colore")), size)
}

/** Testata di una postazione. */
@Composable
internal fun TestataPost(p: JsonObject, titolo: String, sotto: String? = null, azioni: @Composable RowScope.() -> Unit = {}) =
    TestataScheda({ IconaPost(p) }, titolo, sotto, azioni)

/** Scheda come i Panel dell'app; [evidenza] la contorna e la tinge appena (richieste, messaggi, postazione assegnata). */
@Composable
internal fun Scheda(evidenza: Color? = null, onClick: (() -> Unit)? = null, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val forma = RoundedCornerShape(16.dp)
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    val colori = CardDefaults.cardColors(containerColor = evidenza?.copy(alpha = 0.08f)?.compositeOver(base) ?: base)
    val b = evidenza?.let { BorderStroke(1.5.dp, it.copy(alpha = 0.7f)) }
    val dentro: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxWidth().padding(padding), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
    if (onClick != null) Card(onClick, Modifier.fillMaxWidth(), shape = forma, colors = colori, border = b, content = dentro)
    else Card(Modifier.fillMaxWidth(), shape = forma, colors = colori, border = b, content = dentro)
}

/** Riquadro dentro una scheda (note, elenchi). */
@Composable
internal fun Riquadro(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.padding(12.dp), content = content) }
}

/** Testata di una scheda: icona tonda, titolo, sottotitolo e azioni a destra. */
@Composable
internal fun TestataScheda(icona: Painter, c: Color, titolo: String, sotto: String? = null, azioni: @Composable RowScope.() -> Unit = {}) =
    TestataScheda({ IconaTonda(icona, c, 40.dp) }, titolo, sotto, azioni)

@Composable
internal fun TestataScheda(icona: @Composable () -> Unit, titolo: String, sotto: String? = null, azioni: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        icona()
        Column(Modifier.weight(1f)) {
            Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (!sotto.isNullOrEmpty()) Muted(sotto)
        }
        azioni()
    }
}

/** wa.me vuole il prefisso internazionale senza +: i numeri senza prefisso si considerano italiani, come sul web. */
internal fun linkWhatsApp(tel: String): String {
    val pulito = tel.replace(Regex("[^\\d+]"), "")
    val estero = Regex("^(\\+|00)").containsMatchIn(tel.trim())
    return "https://wa.me/" + if (estero) pulito.replace(Regex("^(\\+|00)"), "") else "39" + pulito.replace("+", "")
}

/** Pulsante del telefono, uguale in tutte le schermate del gestionale: apre Chiama, SMS e WhatsApp, come sul web. */
@Composable
internal fun ChiamaBtn(tel: String, descr: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val n = tel.replace(Regex("[^\\d+]"), "")
    Box(modifier) {
        FilledTonalIconButton({ menu = true }) { Icon(ic("phone"), "$descr: chiama o scrivi", Modifier.size(20.dp)) }
        DropdownMenu(menu, { menu = false }) {
            Text(tel, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownMenuItem({ Text("Chiama") }, { menu = false; dial(ctx, n) }, leadingIcon = { Icon(ic("phone"), null, Modifier.size(20.dp)) })
            DropdownMenuItem({ Text("Messaggio (SMS)") }, { menu = false; openUrl(ctx, "smsto:$n") }, leadingIcon = { Icon(ic("msg"), null, Modifier.size(20.dp)) })
            DropdownMenuItem({ Text("WhatsApp") }, { menu = false; openUrl(ctx, linkWhatsApp(tel)) }, leadingIcon = { Icon(ic("wa"), null, Modifier.size(20.dp)) })
        }
    }
}
