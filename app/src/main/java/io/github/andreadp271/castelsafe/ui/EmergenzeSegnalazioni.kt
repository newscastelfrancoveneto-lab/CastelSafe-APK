package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Emergenze
import io.github.andreadp271.castelsafe.data.Repo
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Emergenze dei cittadini nel gestionale del COC: elenco, scheda, nuova emergenza, chiusura. Come la scheda «Emergenze» del portale web.

private val VERDE_OK = Color(0xFF15803D)
private val ROSSO_AGGIUNGI = Color(0xFFDC2626)

/** Tipo mostrato nell'elenco ("" = tutti). */
private var filtroTipo by mutableStateOf("")

/** Scheda «Emergenze» del COC: le più gravi per prime. [vaiAllaMappa] porta alla mappa, dove si tiene premuto nel punto dell'emergenza. */
internal fun LazyListScope.cocEmergenze(em: Em, vaiAllaMappa: () -> Unit) {
    val aperte = em.segnAperte
    item(key = "e-nuova") {
        Button(vaiAllaMappa, colors = ButtonDefaults.buttonColors(containerColor = ROSSO_AGGIUNGI)) {
            Icon(ic("piu"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Nuova emergenza")
        }
    }
    item(key = "e-legenda") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ORD_GRAV.forEach { v -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { GravBadge(v, 18.dp); Text(gcol(v).nome, style = MaterialTheme.typography.labelMedium) } }
        }
    }
    val n = aperte.groupingBy { it.s("tipo") }.eachCount()
    val tipi = TIPI_SEGN.keys.filter { it in n }
    val filtro = filtroTipo.takeIf { it in n }.orEmpty()
    if (tipi.size >= 2) item(key = "e-filtri") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filtro.isEmpty(), { filtroTipo = "" }, { Text("Tutte (${aperte.size})") })
            tipi.forEach { k ->
                FilterChip(filtro == k, { filtroTipo = k }, { Text("${tipoDi(k).nome} (${n[k]})") },
                    leadingIcon = { Icon(ic(tipoDi(k).icona), null, Modifier.size(16.dp)) })
            }
        }
    }
    if (aperte.isEmpty()) item(key = "e-vuoto") { Muted("Nessuna emergenza aperta.") }
    items(aperte.filter { filtro.isEmpty() || it.s("tipo") == filtro }, key = { "g" + it.s("id") }) { g -> SegnCard(em, g) }
    val chiuse = em.segnalazioni.filter { it.s("stato") == "risolta" }.sortedByDescending { it.n("t_chiusa") ?: 0 }.take(20)
    if (chiuse.isNotEmpty()) item(key = "e-risolte") {
        var aperto by rememberSaveable { mutableStateOf(false) }
        Scheda(padding = 14.dp, onClick = { aperto = !aperto }) {
            TestataScheda(ic("archivio"), MaterialTheme.colorScheme.onSurfaceVariant, "Risolte (${chiuse.size})", "Le ultime chiuse") { Icon(ic("giu"), null, Modifier.size(18.dp)) }
            if (aperto) chiuse.forEach { g ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Muted(ora(g.n("t_chiusa") ?: 0)); GravBadge(g.s("gravita"), 16.dp)
                    Text(g.segnNome() + if (g.s("affidata").isNotEmpty()) " → ${g.s("affidata")}" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Scheda di un'emergenza aperta. [dopo] viene chiamata dopo ogni azione (serve a chiudere la finestra in cui la scheda può stare). */
@Composable
internal fun SegnCard(em: Em, g: JsonObject, dopo: () -> Unit = {}) {
    val id = g.s("id"); val gr = gcol(g.s("gravita")); val tipo = tipoDi(g.s("tipo")); val ctx = LocalContext.current
    val dentro = em.squadre.filter { it.s("postazione_id") == id }
    val altre = em.squadre.filter { it.s("postazione_id") != id && it.stato() != "fuori" }
    val cons = g.list("suggerimenti")
    val cont = g.obj("contatto")
    Scheda(gr.colore, padding = 14.dp) {
        Text("EMERGENZA · ${gr.nome.uppercase()}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GravBadge(g.s("gravita"), 36.dp)
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ic(tipo.icona), null, Modifier.size(18.dp)); Text(g.segnNome(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GravTag(g.s("gravita")); Muted(fa(g.n("t") ?: 0) + if (dentro.isNotEmpty()) " · ${dentro.size} ${if (dentro.size == 1) "squadra" else "squadre"}" else "")
                }
            }
        }
        if (g.s("testo").isNotEmpty()) Text(g.s("testo"), style = MaterialTheme.typography.bodyMedium)
        if (cont != null && (cont.s("nome").isNotEmpty() || cont.s("telefono").isNotEmpty())) Riquadro {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(ic("persona"), null, Modifier.size(18.dp)); Text(cont.s("nome").ifEmpty { "Cittadino" }, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                if (cont.s("telefono").isNotEmpty()) ChiamaBtn(cont.s("telefono"), "Chiama il cittadino")
            }
        }
        if (dentro.isNotEmpty()) Riquadro {
            dentro.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(statoColore(s.stato()), 10); Text(s.nome(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Muted(Emergenze.statiNomi[s.stato()] ?: "")
                }
            }
        }
        if (cons.isNotEmpty()) Riquadro {
            Text("★ SQUADRE CONSIGLIATE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = VERDE_OK)
            cons.forEachIndexed { i, x ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) { Text(x.s("nome"), fontWeight = FontWeight.SemiBold); Muted(x.s("motivo")) }
                    val manda = { em.esegui { Emergenze.squadra(x.s("sid"), "postazione_id" to id) }; dopo() }
                    if (i == 0) Button(manda) { Text("Manda qui") } else FilledTonalButton(manda) { Text("Manda qui") }
                }
            }
        }
        if (altre.isNotEmpty()) OutlinedButton({
            em.mostra { c ->
                ScegliDialog("Manda un'altra squadra", altre.map { it.s("id") to (it.nome() + it.s("postazione_id").takeIf { p -> p.isNotEmpty() }?.let { p -> " (da ${em.nomePost(p)})" }.orEmpty()) },
                    onScelta = { sid -> em.esegui { Emergenze.squadra(sid, "postazione_id" to id) }; dopo() }, onChiudi = c)
            }
        }, Modifier.fillMaxWidth()) { Text("+ Manda un'altra squadra…") }
        // i quattro livelli come un solo comando: quello attuale pieno, gli altri solo contornati
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ORD_GRAV.forEach { v ->
                val c = gcol(v); val attuale = v == g.s("gravita")
                Surface(
                    { if (!attuale) { em.esegui { Emergenze.segnalazione(id, "gravita" to v) }; dopo() } }, Modifier.weight(1f), shape = RoundedCornerShape(10.dp),
                    color = if (attuale) c.colore.copy(alpha = 0.18f) else Color.Transparent, border = BorderStroke(if (attuale) 2.dp else 1.dp, if (attuale) c.colore else MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        GravBadge(v, 24.dp); Text(c.nome, style = MaterialTheme.typography.labelSmall, maxLines = 1, fontWeight = if (attuale) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val lat = g.d("lat"); val lon = g.d("lon")
            if (lat != null && lon != null) OutlinedButton({ navigateTo(ctx, lat, lon, g.segnNome()) }) { Icon(ic("naviga"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Naviga") }
            Button({ chiudiEmergenza(em, g, dopo) }, colors = ButtonDefaults.buttonColors(containerColor = VERDE_OK)) { Icon(ic("check"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Risolta") }
            Spacer(Modifier.weight(1f))
            IconButton({ eliminaEmergenza(em, g, dopo) }) { Icon(ic("elimina"), "Elimina l'emergenza", tint = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Chiude l'emergenza: risolta da noi o passata a una forza dell'ordine (per il COC è chiusa subito). Le squadre lì tornano alla sede COC. */
internal fun chiudiEmergenza(em: Em, g: JsonObject, dopo: () -> Unit = {}) = em.mostra { chiudi ->
    var scelta by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = chiudi, title = { Text("Chiudere l'emergenza?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(g.segnNome(), fontWeight = FontWeight.SemiBold)
                Muted("Le squadre che sono lì tornano alla sede COC.")
                Text("Chi se ne è occupato", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                (listOf("" to "Noi (Protezione Civile): risolta") + FDO.map { it to "Passata a: $it" }).forEach { (v, l) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { scelta = v }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RadioButton(v == scelta, null); Text(l)
                    }
                }
            }
        },
        confirmButton = { TextButton({ em.esegui { Emergenze.segnalazioneChiudi(g.s("id"), scelta); Repo.loadSegnalazioni(true) }; chiudi(); dopo() }) { Text("Chiudi") } },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

internal fun eliminaEmergenza(em: Em, g: JsonObject, dopo: () -> Unit = {}) = em.mostra { chiudi ->
    ConfermaDialog("Eliminare l'emergenza?", "${g.segnNome()}\nServe solo per un errore di inserimento: se è stata gestita, segnala come «Risolta».", "Elimina", pericolo = true,
        onOk = { em.esegui { Emergenze.segnalazioneElimina(g.s("id")) }; dopo() }, onChiudi = chiudi)
}

/** Finestra con la scheda di un'emergenza, aperta toccando il suo segnaposto sulla mappa: il COC la gestisce, la squadra può dire «Ci vado». */
internal fun dettaglioEmergenza(em: Em, g: JsonObject) = em.mostra { chiudi ->
    AlertDialog(
        onDismissRequest = chiudi, confirmButton = { TextButton(chiudi) { Text("Chiudi") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (em.coc) SegnCard(em, g, dopo = chiudi) else SegnSquadra(em, g, chiudi)
            }
        },
    )
}

/** Emergenza vista da una squadra: gravità, descrizione, contatto (solo se è la sua destinazione) e «Ci vado» (il COC conferma). */
@Composable
private fun SegnSquadra(em: Em, g: JsonObject, chiudi: () -> Unit) {
    val ctx = LocalContext.current; val s = em.sq
    val mia = s.s("postazione_id") == g.s("id")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GravBadge(g.s("gravita"), 36.dp)
        Column { Text(g.segnNome(), fontWeight = FontWeight.Bold); GravTag(g.s("gravita")) }
    }
    if (g.s("testo").isNotEmpty()) Text(g.s("testo"))
    val cont = g.obj("contatto")
    if (cont != null && (cont.s("nome").isNotEmpty() || cont.s("telefono").isNotEmpty())) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(ic("persona"), null, Modifier.size(18.dp)); Text(cont.s("nome").ifEmpty { "Cittadino" }, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        if (cont.s("telefono").isNotEmpty()) ChiamaBtn(cont.s("telefono"), "Chiama il cittadino")
    }
    val lat = g.d("lat"); val lon = g.d("lon")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (lat != null && lon != null) OutlinedButton({ navigateTo(ctx, lat, lon, g.segnNome()) }) { Icon(ic("naviga"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Naviga") }
        if (!mia && s.stato() != "fuori") Button({ em.esegui { Emergenze.miaSquadra("postazione_id" to g.s("id"), "motivo" to "Ci andiamo noi") }; chiudi() }) { Text("Ci vado") }
    }
}

/** Foglio «Nuova emergenza» nel punto [lat],[lon] scelto sulla mappa. Il tipo propone una gravità di partenza, che il COC può cambiare. */
@OptIn(ExperimentalLayoutApi::class)
internal fun nuovaEmergenza(em: Em, lat: Double, lon: Double) = em.mostra { chiudi ->
    var tipo by remember { mutableStateOf("allagamento") }
    var grav by remember { mutableStateOf(tipoDi("allagamento").gravita) }
    var scelta by remember { mutableStateOf(false) } // la gravità è stata scelta a mano: il tipo non la cambia più
    var testo by remember { mutableStateOf("") }
    var indirizzo by remember { mutableStateOf("") }
    var nome by remember { mutableStateOf("") }
    var tel by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (indirizzo.isEmpty()) indirizzo = Emergenze.indirizzoOsm(lat, lon) }
    AlertDialog(
        onDismissRequest = chiudi, title = { Text("Nuova emergenza") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Muted("Compila quello che sai: il telefono del cittadino lo vede solo la squadra che mandi.")
                Text("Che cosa succede?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TIPI_SEGN.forEach { (k, t) ->
                        FilterChip(tipo == k, { tipo = k; if (!scelta) grav = t.gravita }, { Text(t.nome) }, leadingIcon = { Icon(ic(t.icona), null, Modifier.size(16.dp)) })
                    }
                }
                Text("Gravità", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ORD_GRAV.forEach { v ->
                        val c = gcol(v); val att = v == grav
                        Surface({ grav = v; scelta = true }, Modifier.weight(1f), shape = RoundedCornerShape(10.dp), color = if (att) c.colore.copy(alpha = 0.18f) else Color.Transparent,
                            border = BorderStroke(if (att) 2.dp else 1.dp, if (att) c.colore else MaterialTheme.colorScheme.outlineVariant)) {
                            Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                GravBadge(v, 24.dp); Text(c.nome, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
                Muted(gcol(grav).aiuto)
                OutlinedTextField(testo, { testo = it }, Modifier.fillMaxWidth(), label = { Text("Descrizione (facoltativa)") }, placeholder = { Text(tipoDi(tipo).esempio) }, minLines = 2, maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                OutlinedTextField(indirizzo, { indirizzo = it }, Modifier.fillMaxWidth(), label = { Text("Indirizzo") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome del cittadino") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                OutlinedTextField(tel, { tel = it }, Modifier.fillMaxWidth(), label = { Text("Telefono del cittadino") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            }
        },
        confirmButton = {
            TextButton({
                em.esegui { Emergenze.segnalazioneNuova("tipo" to tipo, "gravita" to grav, "testo" to testo.trim(), "indirizzo" to indirizzo.trim(), "lat" to lat, "lon" to lon,
                    "contatto" to buildJsonObject { put("nome", nome.trim()); put("telefono", tel.trim()) }) }
                chiudi()
            }) { Text("Registra") }
        },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}
