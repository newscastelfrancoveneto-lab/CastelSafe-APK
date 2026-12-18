package io.github.andreadp271.castelsafe.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Emergenze
import io.github.andreadp271.castelsafe.data.SchedaRegione
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

/** Un passo della procedura: [tc]/[hc] sono i testi per il COC che crea la squadra (se diversi). */
private class PassoWz(val k: String, val t: String, val h: String, val tc: String? = null, val hc: String? = null, val solo: Boolean? = null)

private val PASSI = listOf(
    PassoWz("nome", "Che squadra è?", "Codice identificativo, tipologia di associazione (si può lasciare vuota) e comune di provenienza.", solo = true),
    PassoWz("stato", "Come è la squadra adesso?", "Tocca la risposta giusta."),
    PassoWz("capo", "Chi è il caposquadra?", "Il COC userà questo numero per chiamarvi.", hc = "Il numero servirà per chiamare la squadra."),
    PassoWz("membri", "Chi c'è in squadra?", "Scrivi nome e cognome e tocca «Aggiungi». Ripeti per ogni persona."),
    PassoWz("mezzi", "Quali mezzi avete?", "Tocca un suggerimento oppure scrivilo. Se non ce ne sono, tocca «Avanti».", tc = "Quali mezzi ha?"),
    PassoWz("attrezzi", "Quali attrezzi avete?", "Tocca un suggerimento oppure scrivilo. Se non ce ne sono, tocca «Avanti».", tc = "Quali attrezzi ha?"),
    PassoWz("postazione_id", "Dove siete?", "Scegli la postazione in cui vi trovate adesso.", tc = "In quale postazione va?", hc = "Parte dalla sede COC: cambiala solo se serve."),
    PassoWz("fine", "Controlla e invia", "Se è tutto giusto, tocca «Invia al COC».", tc = "Controlla e crea", hc = "Se è tutto giusto, tocca «Crea squadra»."),
)

/** Dall'elenco delle organizzazioni di volontariato di PC (wiki OpenStreetMap IT:Protezione_Civile); vuoto = non indicata. */
private val TIPOLOGIE = listOf("ANC", "ANA", "Comunale", "Associazione Nazionale Bersaglieri", "ANPS", "Altra associazione d'arma", "Croce Rossa Italiana",
    "Pubblica assistenza (ANPAS, Misericordie)", "Soccorso alpino (CNSAS)", "Radioamatori", "Cinofili", "Scout", "Altra organizzazione di volontariato")

private val STATI_AIUTO = mapOf("disponibile" to "Pronti per un intervento", "impegnata" to "Sta lavorando adesso",
    "trasferimento" to "Sta andando verso un posto", "fuori" to "Non può intervenire")

/** Dati compilati nella procedura, partendo dalla squadra com'è (o vuota, per una nuova). */
private class WzDati(s: JsonObject) {
    var nome by mutableStateOf(s.s("nome"))
    var codice by mutableStateOf(s.s("codice_id"))
    var tipologia by mutableStateOf(s.s("tipologia"))
    var provenienza by mutableStateOf(s.s("provenienza"))
    /** Nome mostrato: quello dato (scheda PDF) oppure tipologia, comune e codice messi in fila. */
    val nomeFinale get() = nome.trim().ifEmpty { listOf(tipologia, provenienza, codice).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ") }
    var stato by mutableStateOf(s.stato())
    var capo by mutableStateOf(s.s("capo"))
    var telefono by mutableStateOf(s.s("telefono"))
    val membri = s.strs("membri").toMutableStateList()
    val mezzi = s.strs("mezzi").toMutableStateList()
    val attrezzi = s.strs("attrezzi").toMutableStateList()
    var postazione by mutableStateOf(s.s("postazione_id"))
    /** Giorni di impiego letti dal PDF regionale: gli orari del turno li imposta il COC. */
    var impiegoDal = ""
    var impiegoAl = ""

    fun lista(k: String): SnapshotStateList<String> = when (k) { "membri" -> membri; "mezzi" -> mezzi; else -> attrezzi }

    /** Campi cambiati rispetto a [s], con il valore da inviare al server. */
    fun cambi(s: JsonObject): List<Pair<String, Any?>> = buildList {
        if (stato != s.stato()) add("stato" to stato)
        if (capo.trim() != s.s("capo")) add("capo" to capo.trim())
        if (telefono.trim() != s.s("telefono")) add("telefono" to telefono.trim())
        for (k in LISTE_SQ) if (lista(k).toList() != s.strs(k)) add(k to lista(k).toList())
        if (postazione != s.s("postazione_id")) add("postazione_id" to postazione.ifEmpty { null })
    }
}

/**
 * Procedura guidata a tutto schermo, come sul web: [nuova] = il COC crea una squadra (alla fine QR e codice),
 * altrimenti la squadra rivede e invia i propri dati.
 */
@Composable
internal fun WizardSquadra(em: Em, nuova: Boolean, onChiudi: () -> Unit) {
    var giro by remember { mutableIntStateOf(0) }
    key(giro) { WizardCorpo(em, nuova, onChiudi) { giro++ } }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun WizardCorpo(em: Em, nuova: Boolean, onChiudi: () -> Unit, onAncora: () -> Unit) {
    val orig = remember { if (nuova) buildJsonObject { put("postazione_id", kotlinx.serialization.json.JsonPrimitive("coc")) } else em.sq } // una squadra nuova parte dalla sede COC
    val d = remember { WzDati(orig) }
    val passi = remember { PASSI.filter { it.solo == null || it.solo == nuova } }
    var i by remember { mutableIntStateOf(0) }
    var ritorno by remember { mutableStateOf(false) } // arrivati da «Cambia» nel riepilogo: «Avanti» torna lì
    var errore by remember { mutableStateOf<String?>(null) }
    var fatta by remember { mutableStateOf<JsonObject?>(null) }
    var invio by remember { mutableStateOf(false) }
    var uscita by remember { mutableStateOf(false) }
    var conferma by remember { mutableStateOf<List<Pair<String, Any?>>?>(null) }
    var scritto by remember(i) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val p = passi[i]
    var pdfMsg by remember { mutableStateOf<String?>(null) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pdfMsg = "Leggo la scheda…"
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { SchedaRegione.leggi(righePdf(ctx, uri)) } }
                .onSuccess { sc ->
                    if (sc == null) { pdfMsg = "Il file non sembra un modulo di accreditamento squadra."; return@onSuccess }
                    d.nome = sc.nome; d.codice = sc.id; d.capo = sc.capo; d.telefono = sc.telefono; d.impiegoDal = sc.impiegoDal; d.impiegoAl = sc.impiegoAl
                    listOf(d.membri to sc.membri, d.mezzi to sc.mezzi, d.attrezzi to sc.attrezzi).forEach { (l, v) -> l.clear(); l.addAll(v) }
                    pdfMsg = null; errore = null; ritorno = false
                    i = passi.lastIndex // diretti al riepilogo: ogni voce ha «Cambia»
                }
                .onFailure { pdfMsg = "Impossibile leggere il PDF: ${it.message ?: "file non valido"}" }
        }
    }

    fun esci() { if (fatta != null || (d.cambi(orig).isEmpty() && d.nomeFinale.isBlank())) onChiudi() else uscita = true }
    fun tieniScritto() { // un nome scritto ma non aggiunto non va perso
        val t = scritto.trim()
        if (p.k in LISTE_SQ && t.isNotEmpty() && t !in d.lista(p.k)) d.lista(p.k).add(t)
        scritto = ""
    }
    fun vai(n: Int) {
        tieniScritto()
        val c = d.capo.trim() // il caposquadra entra subito tra le persone
        if (p.k == "capo" && c.isNotEmpty() && c !in d.membri) d.membri.add(0, c)
        if (p.k == "nome" && d.nomeFinale.isBlank()) { errore = "Scrivi almeno il codice o il comune per continuare."; return }
        errore = null
        i = if (ritorno) passi.lastIndex else n
        ritorno = false
    }
    fun invia() {
        if (invio) return
        if (!nuova) {
            val c = d.cambi(orig)
            if (c.isEmpty()) onChiudi() else conferma = c
            return
        }
        invio = true
        scope.launch {
            runCatching {
                Emergenze.squadraNuova(
                    "nome" to d.nome.trim(), "codice_id" to d.codice.trim(), "tipologia" to d.tipologia, "provenienza" to d.provenienza.trim(), "stato" to d.stato, "capo" to d.capo.trim(), "telefono" to d.telefono.trim(),
                    "membri" to d.membri.toList(), "mezzi" to d.mezzi.toList(), "attrezzi" to d.attrezzi.toList(), "postazione_id" to d.postazione.ifEmpty { null },
                    "impiego_dal" to d.impiegoDal, "impiego_al" to d.impiegoAl,
                )
            }.onSuccess { fatta = it; em.esegui { } }.onFailure { errore = it.message ?: "Creazione non riuscita" }
            invio = false
        }
    }

    BackHandler { if (fatta == null && i > 0) { ritorno = false; i-- } else esci() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val s = fatta
        if (s != null) {
            Column(Modifier.fillMaxSize()) {
                Bar("Squadra creata", s.nome(), onBack = onChiudi)
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconaTonda(ic("check"), androidx.compose.ui.graphics.Color(0xFF16A34A), 56.dp)
                    Text("${s.nome()} è pronta", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Muted("Fai inquadrare questo QR al caposquadra: entrerà subito, senza password.")
                    QrImmagine(linkInvito(s.s("codice")), Modifier.size(240.dp))
                    Muted("Oppure detta il codice:")
                    CodiceGrande(s.s("codice"))
                    OutlinedButton({ condividiInvito(ctx, s) }) { Icon(ic("qr"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Condividi l'invito") }
                }
                Row(Modifier.navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onAncora, Modifier.weight(1f)) { Icon(ic("piu"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Un'altra squadra", maxLines = 1) }
                    Button(onChiudi, Modifier.weight(1f)) { Text("Fatto") }
                }
            }
            return@Surface
        }
        Column(Modifier.fillMaxSize().imePadding()) {
            Bar(if (nuova) "Nuova squadra" else "La vostra squadra", "Passo ${i + 1} di ${passi.size}", onBack = ::esci)
            LinearProgressIndicator({ (i + 1f) / passi.size }, Modifier.fillMaxWidth())
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text((if (nuova) p.tc else null) ?: p.t, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Muted((if (nuova) p.hc else null) ?: p.h)
                when (p.k) {
                    "nome" -> {
                        OutlinedButton({ pdf.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Icon(ic("doc"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Compila da scheda PDF della Regione")
                        }
                        Muted(pdfMsg ?: "Carica il «Modulo accreditamento squadra»: nome, persone e mezzi si compilano da soli e li controlli prima di creare.")
                        OutlinedTextField(d.codice, { d.codice = it; errore = null }, Modifier.fillMaxWidth(), label = { Text("Codice identificativo") },
                            placeholder = { Text("es. 123") }, singleLine = true, isError = errore != null, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
                        var aperto by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton({ aperto = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Text("Tipologia: " + d.tipologia.ifEmpty { "non indicata" }, Modifier.weight(1f))
                            }
                            DropdownMenu(aperto, { aperto = false }) {
                                (listOf("") + TIPOLOGIE).forEach { t -> DropdownMenuItem({ Text(t.ifEmpty { "— non indicata —" }) }, { d.tipologia = t; errore = null; aperto = false }) }
                            }
                        }
                        OutlinedTextField(d.provenienza, { d.provenienza = it; errore = null }, Modifier.fillMaxWidth(), label = { Text("Provenienza (comune)") },
                            placeholder = { Text("es. Castelfranco Veneto") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                    }
                    "stato" -> STATI_ORDINE.forEach { v ->
                        Opzione(d.stato == v, { d.stato = v; vai(i + 1) }, { Dot(statoColore(v), 16) }, Emergenze.statiNomi[v] ?: v, STATI_AIUTO[v])
                    }
                    "capo" -> {
                        OutlinedTextField(d.capo, { d.capo = it }, Modifier.fillMaxWidth(), label = { Text("Nome e cognome") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
                        OutlinedTextField(d.telefono, { d.telefono = it }, Modifier.fillMaxWidth(), label = { Text("Numero di telefono") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    }
                    "membri", "mezzi", "attrezzi" -> {
                        val l = d.lista(p.k)
                        val fr = remember { FocusRequester() }
                        fun aggiungi() { tieniScritto(); fr.requestFocus() }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(scritto, { scritto = it }, Modifier.weight(1f).focusRequester(fr), singleLine = true,
                                placeholder = { Text(if (p.k == "membri") "Nome e cognome" else "Scrivi qui") },
                                keyboardOptions = KeyboardOptions(capitalization = if (p.k == "membri") KeyboardCapitalization.Words else KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { aggiungi() }))
                            FilledTonalButton(::aggiungi, enabled = scritto.isNotBlank()) { Text("Aggiungi") }
                        }
                        val sugg = when (p.k) { "mezzi" -> SUGG_MEZZI; "attrezzi" -> SUGG_ATTREZZI; else -> listOf(d.capo.trim()).filter { it.isNotEmpty() } }.filter { it !in l }
                        if (sugg.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            sugg.forEach { v -> SuggestionChip({ l.add(v) }, { Text(v) }, icon = { Icon(ic("piu"), null, Modifier.size(16.dp)) }) }
                        }
                        if (l.isNotEmpty()) Panel(padding = 8.dp) {
                            l.forEachIndexed { n, v ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(v, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
                                    IconButton({ l.removeAt(n) }) { Icon(ic("elimina"), "Togli $v", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                        Muted(if (l.isEmpty()) "La lista è vuota." else "Totale: ${l.size}")
                    }
                    "postazione_id" -> {
                        em.postazioni.forEach { po -> Opzione(d.postazione == po.s("id"), { d.postazione = po.s("id"); vai(i + 1) }, { IconaPost(po, 32.dp) }, po.nome(), po.s("note").ifBlank { null }) }
                        if (!nuova) Opzione(d.postazione.isEmpty(), { d.postazione = ""; vai(i + 1) }, { IconaTonda(ic("pin"), MaterialTheme.colorScheme.outline, 32.dp) },
                            "Non siamo in una postazione", null)
                    }
                    else -> Riepilogo(d, em, nuova, passi) { n -> ritorno = true; i = n }
                }
                if (p.k == "fine" && !nuova) {
                    val c = d.cambi(orig).size
                    Muted(if (c == 0) "Non hai cambiato niente." else "Hai cambiato ${if (c == 1) "1 informazione" else "$c informazioni"}.")
                }
                errore?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            Row(Modifier.navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (i > 0) OutlinedButton({ ritorno = false; errore = null; i-- }, Modifier.weight(1f)) { Text("Indietro") }
                if (i == passi.lastIndex) Button(::invia, Modifier.weight(1f), enabled = !invio) {
                    Icon(ic("check"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(if (invio) "Attendi…" else if (nuova) "Crea squadra" else "Invia al COC", maxLines = 1)
                } else Button({ vai(i + 1) }, Modifier.weight(1f)) { Text("Avanti") }
            }
        }
    }

    if (uscita) ConfermaDialog("Uscire senza salvare?", "Quello che hai inserito andrà perso.", "Esci", true, onChiudi) { uscita = false }
    conferma?.let { c ->
        val elenco = c.joinToString("\n") { (k, v) -> "• ${ETICHETTE[k] ?: k}: ${mostra(em, k, orig, null)} → ${mostra(em, k, null, v)}" }
        ConfermaDialog("Inviare al COC?", elenco, "Invia", false, {
            em.esegui { Emergenze.miaSquadra(*c.toTypedArray()) }
            em.avviso("Informazioni inviate al COC.")
            onChiudi()
        }) { conferma = null }
    }
}

private val ETICHETTE = CAMPI_SQ + mapOf("stato" to "Stato", "postazione_id" to "Postazione")

/** Valore leggibile di un campo: dalla squadra [s] oppure il nuovo valore [v]. */
private fun mostra(em: Em, k: String, s: JsonObject?, v: Any?): String {
    val x: Any? = s?.let { if (k in LISTE_SQ) it.strs(k) else it.s(k) } ?: v
    return when {
        k == "stato" -> Emergenze.statiNomi[x as? String] ?: "—"
        k == "postazione_id" -> em.postazione(x as? String)?.nome() ?: "nessuna"
        x is List<*> -> x.joinToString(", ").ifEmpty { "—" }
        else -> (x as? String).orEmpty().ifEmpty { "—" }
    }
}

/** Scelta grande, da toccare con un dito anche coi guanti. */
@Composable
private fun Opzione(scelta: Boolean, onClick: () -> Unit, icona: @Composable () -> Unit, titolo: String, sotto: String?) {
    val c = MaterialTheme.colorScheme.primary
    Surface(
        onClick, Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = RoundedCornerShape(14.dp),
        color = if (scelta) c.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainer,
        border = if (scelta) BorderStroke(2.dp, c) else null,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            icona()
            Column(Modifier.weight(1f)) {
                Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                sotto?.let { Muted(it) }
            }
            if (scelta) Icon(ic("check"), null, Modifier.size(22.dp), tint = c)
        }
    }
}

@Composable
private fun Riepilogo(d: WzDati, em: Em, nuova: Boolean, passi: List<PassoWz>, onCambia: (Int) -> Unit) {
    @Composable
    fun riga(k: String, label: String, valore: String) {
        val n = passi.indexOfFirst { it.k == k }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Muted(label)
                Text(valore.ifBlank { "non indicato" }, style = MaterialTheme.typography.bodyLarge,
                    color = if (valore.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            }
            TextButton({ onCambia(n) }) { Text("Cambia") }
        }
    }
    Panel(padding = 12.dp) {
        if (nuova) riga("nome", "Squadra", d.nomeFinale)
        riga("stato", "Stato", Emergenze.statiNomi[d.stato] ?: d.stato)
        riga("capo", "Caposquadra", listOf(d.capo.trim(), d.telefono.trim()).filter { it.isNotEmpty() }.joinToString(" · "))
        riga("membri", "Persone", if (d.membri.isEmpty()) "" else "${d.membri.size} · " + d.membri.joinToString(", "))
        riga("mezzi", "Mezzi", d.mezzi.joinToString(", "))
        riga("attrezzi", "Attrezzi", d.attrezzi.joinToString(", "))
        riga("postazione_id", "Postazione", em.postazione(d.postazione)?.nome() ?: "nessuna")
    }
}
