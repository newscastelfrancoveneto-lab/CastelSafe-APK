package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Place
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Config
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun JsonObject.aperta() = this["gestita"].let { it == null || it is JsonNull }

/** Richieste delle squadre ancora da prendere in carico: stanno in cima a ogni scheda del COC. */
internal fun LazyListScope.richiesteAperte(em: Em) {
    items(em.richieste.filter { it.aperta() }) { r ->
        val ctx = LocalContext.current
        val sq = em.squadra(r.s("sid"))
        val rosso = Color(0xFFDC2626)
        Scheda(Color(0xFFFEF2F2), rosso) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconaTonda(Icons.Filled.Notifications, rosso, 48.dp)
                Column {
                    Text("${sq?.s("nome") ?: r.s("squadra")}: ${Emergenze.richiesteNomi[r.s("tipo")] ?: r.s("tipo")}", fontWeight = FontWeight.Bold, color = Color(0xFF991B1B))
                    Muted("${ora(r.n("t") ?: 0)} · ${fa(r.n("t") ?: 0)}")
                }
            }
            if (r.s("testo").isNotEmpty()) Text(r.s("testo"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ em.esegui { Emergenze.gestita(r.s("id")) } }) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Presa in carico") }
                if (sq != null && sq.s("telefono").isNotEmpty()) OutlinedButton({ dial(ctx, sq.s("telefono")) }) { Icon(Icons.Filled.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Chiama capo") }
            }
        }
    }
}

// ---------------------------------------------------------------- squadre
internal fun LazyListScope.cocSquadre(em: Em, filtro: String, onFiltro: (String) -> Unit) {
    val sq = em.squadre
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ nuovaSquadra(em) }, Modifier.weight(1f)) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Nuova squadra") }
            OutlinedButton({ messaggio(em, null) }, Modifier.weight(1f)) { Icon(Icons.Filled.ChatBubbleOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Messaggio a tutte", maxLines = 1) }
        }
    }
    item {
        val inServ = em.presenze.count { it["uscita"] == null || it["uscita"] is JsonNull }
        val persone = sq.sumOf { it.strs("membri").size }
        val zitte = sq.count { it.silente() }
        Panel {
            STATI_ORDINE.chunked(2).forEach { riga ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    riga.forEach { k ->
                        Surface(Modifier.weight(1f).clickable { onFiltro(if (filtro == k) "" else k) }, shape = RoundedCornerShape(12.dp), color = Color(0xFFF1F5F9),
                            border = if (filtro == k) androidx.compose.foundation.BorderStroke(2.dp, statoColore(k)) else null) {
                            Column(Modifier.padding(12.dp)) {
                                Text(sq.count { it.s("stato").ifEmpty { "disponibile" } == k }.toString(), color = statoColore(k), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
                                Text(Emergenze.statiNomi[k] ?: k, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            Text("$persone persone · $inServ in servizio · ${sq.sumOf { it.strs("mezzi").size }} mezzi", style = MaterialTheme.typography.bodyMedium)
            if (zitte > 0) TextButton({ onFiltro(if (filtro == "silenti") "" else "silenti") }) { Text("$zitte senza notizie da 30 min" + if (filtro == "silenti") " (filtro attivo)" else "") }
            if (filtro.isNotEmpty() && filtro != "silenti") TextButton({ onFiltro("") }) { Text("Mostra tutte") }
        }
    }
    val ult = em.messaggi.takeLast(3).reversed()
    if (ult.isNotEmpty()) item {
        Panel {
            Text("Ultimi messaggi inviati", fontWeight = FontWeight.SemiBold)
            ult.forEach { m ->
                val a = m.s("a")
                val letti = m.obj("letti")?.keys.orEmpty().count { em.squadra(it) != null }
                val stato = if (a.isNotEmpty()) (if (m.obj("letti")?.containsKey(a) == true) "Ricevuto" else "Non ancora letto") else "Letto da $letti/${sq.size}"
                Column(Modifier.padding(top = 6.dp)) {
                    Muted("${ora(m.n("t") ?: 0)} · ${if (a.isEmpty()) "Tutte le squadre" else em.squadra(a)?.s("nome") ?: "squadra eliminata"} · $stato")
                    Text(m.s("testo"))
                }
            }
        }
    }
    val elenco = sq.sortedBy { it.s("nome").lowercase() }.filter {
        filtro.isEmpty() || if (filtro == "silenti") it.silente() else it.s("stato").ifEmpty { "disponibile" } == filtro
    }
    if (elenco.isEmpty()) item { Muted(if (filtro.isNotEmpty()) "Nessuna squadra con questo filtro." else "Nessuna squadra.") }
    items(elenco, key = { it.s("id") }) { SquadraCard(em, it) }
}

@Composable
private fun SquadraCard(em: Em, s: JsonObject) {
    var aperta by rememberSaveable(s.s("id")) { mutableStateOf(false) }
    val ctx = LocalContext.current
    val p = em.postazione(s.s("postazione_id"))
    val visto = em.st.obj("visto")?.get(s.s("id"))?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() }
    val inLinea = visto != null && adesso() - visto < 20
    Scheda(onClick = { aperta = !aperta }) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(top = 6.dp)) { Dot(statoColore(s.s("stato").ifEmpty { "disponibile" }), 16) }
            Column(Modifier.weight(1f)) {
                Text(s.s("nome"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Muted("${Emergenze.statiNomi[s.s("stato")] ?: "—"} · ${p?.s("nome") ?: "senza postazione"}")
                if (s.s("posizione").isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Place, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(4.dp)); Text(s.s("posizione"), style = MaterialTheme.typography.bodyMedium) }
                s.n("aggiornata")?.let { Muted("aggiornata ${fa(it)}" + if (inLinea) " · in linea" else "") }
                Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFF1F5F9)) { Text(s.s("codice"), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontWeight = FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp)) }
            }
            if (s.s("telefono").isNotEmpty()) OutlinedIconButton({ dial(ctx, s.s("telefono")) }) { Icon(Icons.Filled.Call, "Chiama il capo di ${s.s("nome")}") }
            Icon(if (aperta) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, Modifier.padding(top = 8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (aperta) {
            Spacer(Modifier.height(8.dp))
            CAMPI_SQ.keys.forEach { k ->
                val v = if (k in LISTE_SQ) s.strs(k).let { l -> if (k == "membri" && l.isNotEmpty()) "${l.size} · " + l.joinToString(", ") else l.joinToString(", ") } else s.s(k)
                RigaCampo(CAMPI_SQ[k]!!, v) { em.modificaCampo(s, k) }
            }
            s.obj("gps")?.let { Muted("GPS: ${fa(it.n("t") ?: 0)}" + (it.n("acc")?.takeIf { a -> a > 0 }?.let { a -> " · ±$a m" } ?: "")) }
            PresenzeBox(em, s)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ em.cambiaStato(s) }, Modifier.weight(1f)) { Text("Stato") }
                OutlinedButton({ em.cambiaPostazione(s) }, Modifier.weight(1f)) { Text("Postazione") }
                OutlinedButton({ messaggio(em, s) }, Modifier.weight(1f)) { Text("Messaggio") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.s("telefono").isNotEmpty()) TextButton({ dial(ctx, s.s("telefono")) }) { Text("Chiama capo") }
                val lat = p?.d("lat"); val lon = p?.d("lon")
                if (lat != null && lon != null) TextButton({ navigateTo(ctx, lat, lon, p.s("nome")) }) { Text("Naviga") }
                TextButton({ invito(ctx, s) }) { Text("Invito") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val err = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                TextButton({ em.mostra { c -> ConfermaDialog("Nuovo codice", "La squadra ${s.s("nome")} dovrà rientrare con il nuovo codice. Procedere?", "Genera", true, { em.esegui { Emergenze.nuovoCodice(s.s("id")) } }, c) } }, colors = err) { Text("Nuovo codice") }
                TextButton({ em.mostra { c -> ConfermaDialog("Elimina squadra", "Eliminare ${s.s("nome")}? Non si può annullare.", "Elimina", true, { em.esegui { Emergenze.squadraElimina(s.s("id")) } }, c) } }, colors = err) { Text("Elimina") }
            }
        }
    }
}

private fun invito(ctx: android.content.Context, s: JsonObject) {
    val link = Config.SQUADRE_API.removeSuffix("api/") + "?codice=" + s.s("codice")
    share(ctx, "CastelSafe · gestione emergenze\nSquadra: ${s.s("nome")}\nCodice di accesso: ${s.s("codice")}\nOppure apri: $link")
}

/** Messaggio del COC: a una squadra o (s == null) a tutte. */
internal fun messaggio(em: Em, s: JsonObject?) = em.mostra { chiudi ->
    var t by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = chiudi, title = { Text(if (s == null) "Messaggio a tutte le squadre" else "Messaggio a ${s.s("nome")}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, label = { Text("Testo") })
                MSG_PRONTI.forEach { m -> AssistChip({ t = m }, { Text(m) }) }
            }
        },
        confirmButton = { TextButton({ em.esegui { Emergenze.messaggio(s?.s("id"), t.trim()) }; chiudi() }, enabled = t.isNotBlank()) { Text("Invia") } },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

private fun nuovaSquadra(em: Em) = em.mostra { chiudi ->
    var nome by remember { mutableStateOf("") }
    var prov by remember { mutableStateOf("") }
    var capo by remember { mutableStateOf("") }
    var tel by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    fun campo(v: String, l: String, set: (String) -> Unit, tipo: KeyboardType = KeyboardType.Text) =
        @Composable { OutlinedTextField(v, set, Modifier.fillMaxWidth(), label = { Text(l) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = tipo, capitalization = KeyboardCapitalization.Words)) }
    AlertDialog(
        onDismissRequest = chiudi, title = { Text("Nuova squadra") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                campo(nome, "Nome squadra", { nome = it })()
                campo(prov, "Provenienza / ente", { prov = it })()
                campo(capo, "Caposquadra", { capo = it })()
                campo(tel, "Telefono del caposquadra", { tel = it }, KeyboardType.Phone)()
                Muted("Mezzi, attrezzi e persone si aggiungono dopo, dalla scheda della squadra.")
            }
        },
        confirmButton = {
            TextButton({
                em.esegui {
                    val s = Emergenze.squadraNuova("nome" to nome, "provenienza" to prov, "capo" to capo, "telefono" to tel)
                    em.mostra { c2 ->
                        AlertDialog(onDismissRequest = c2, title = { Text("Squadra creata") },
                            text = { Text("${s.s("nome")}\nCodice di accesso: ${s.s("codice")}") },
                            confirmButton = { TextButton({ invito(ctx, s); c2() }) { Text("Condividi invito") } },
                            dismissButton = { TextButton(c2) { Text("Chiudi") } })
                    }
                }
                chiudi()
            }, enabled = nome.isNotBlank()) { Text("Crea") }
        },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

// ---------------------------------------------------------------- postazioni
internal fun LazyListScope.cocPostazioni(em: Em, vaiAllaMappa: () -> Unit) {
    item {
        Button(vaiAllaMappa) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Aggiungi postazione") }
    }
    items(em.postazioni, key = { it.s("id") }) { p ->
        val dentro = em.squadre.filter { (it.s("postazione_id")) == p.s("id") }
        val coc = p.s("id") == "coc"
        val ctx = LocalContext.current
        Scheda(striscia = colore(p.s("colore"))) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconaTonda(Icons.Filled.Place, colore(p.s("colore")), 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.s("nome"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Muted((if (coc) "Sede COC · " else "") + if (dentro.isEmpty()) "nessuna squadra" else "${dentro.size} squadre · ${dentro.sumOf { it.strs("membri").size }} persone")
                }
                if (!coc) IconButton({ modificaPostazione(em, p) }) { Icon(Icons.Default.Edit, "Modifica ${p.s("nome")}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (p.s("note").isNotEmpty()) Muted(p.s("note"))
            dentro.forEach { s ->
                Riquadro {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.s("nome"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Muted("${s.strs("membri").size}"); Dot(statoColore(s.s("stato").ifEmpty { "disponibile" }))
                        IconButton({ em.cambiaPostazione(s) }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Place, "Cambia postazione di ${s.s("nome")}", Modifier.size(20.dp)) }
                        if (s.s("telefono").isNotEmpty()) IconButton({ dial(ctx, s.s("telefono")) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Call, "Chiama ${s.s("nome")}", Modifier.size(20.dp)) }
                    }
                }
            }
            val lat = p.d("lat"); val lon = p.d("lon")
            if (lat != null && lon != null) OutlinedButton({ navigateTo(ctx, lat, lon, p.s("nome")) }) { Icon(Icons.Filled.Navigation, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Naviga") }
        }
    }
    val senza = em.squadre.filter { it.s("postazione_id").isEmpty() }
    item {
        Panel {
            Text("Senza postazione", fontWeight = FontWeight.SemiBold)
            Muted(if (senza.isEmpty()) "tutte le squadre hanno una postazione" else "${senza.size} da assegnare")
            senza.forEach { s -> TextButton({ em.cambiaPostazione(s) }) { Text("${s.s("nome")} → assegna") } }
        }
    }
}

/** Modulo di una postazione: [p] null = nuova, con le coordinate del punto scelto sulla mappa. */
internal fun modificaPostazione(em: Em, p: JsonObject?, lat0: Double? = null, lon0: Double? = null) = em.mostra { chiudi ->
    var nome by remember { mutableStateOf(p?.s("nome").orEmpty()) }
    var note by remember { mutableStateOf(p?.s("note").orEmpty()) }
    var lat by remember { mutableStateOf((p?.d("lat") ?: lat0)?.toString().orEmpty()) }
    var lon by remember { mutableStateOf((p?.d("lon") ?: lon0)?.toString().orEmpty()) }
    var col by remember { mutableStateOf(p?.s("colore")?.ifEmpty { null } ?: COLORI[5]) }
    var icona by remember { mutableStateOf(p?.s("icona")?.ifEmpty { null } ?: "casa") }
    val ok = nome.isNotBlank() && lat.replace(',', '.').toDoubleOrNull() != null && lon.replace(',', '.').toDoubleOrNull() != null
    AlertDialog(
        onDismissRequest = chiudi, title = { Text(if (p == null) "Nuova postazione" else "Modifica postazione") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(lat, { lat = it }, Modifier.weight(1f), label = { Text("Latitudine") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(lon, { lon = it }, Modifier.weight(1f), label = { Text("Longitudine") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                Muted("Colore")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    COLORI.forEach { c -> Surface(Modifier.size(if (c == col) 34.dp else 28.dp).clickable { col = c }, shape = androidx.compose.foundation.shape.CircleShape, color = colore(c)) { } }
                }
                Muted("Icona")
                val nomi = em.st.strs("icone").ifEmpty { NOMI_ICONE.keys.toList() }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    nomi.forEach { i -> FilterChip(i == icona, { icona = i }, { Text(NOMI_ICONE[i] ?: i) }) }
                }
                if (p != null) TextButton({
                    chiudi()
                    em.mostra { c2 -> ConfermaDialog("Elimina postazione", "Eliminare ${p.s("nome")}? Le squadre assegnate restano senza postazione.", "Elimina", true, { em.esegui { Emergenze.postazioneElimina(p.s("id")) } }, c2) }
                }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Elimina postazione") }
            }
        },
        confirmButton = {
            TextButton({
                em.esegui {
                    Emergenze.postazione(p?.s("id"), "nome" to nome, "note" to note, "lat" to lat.replace(',', '.').toDouble(), "lon" to lon.replace(',', '.').toDouble(), "colore" to col, "icona" to icona)
                }
                chiudi()
            }, enabled = ok) { Text("Salva") }
        },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

// ---------------------------------------------------------------- dati del COC
private val CAMPI_COC = listOf(
    "Sede" to listOf("sede_nome" to "Nome della sede", "sede_indirizzo" to "Indirizzo della sede", "sede_lat" to "Latitudine sede", "sede_lon" to "Longitudine sede"),
    "Responsabile COC" to listOf("capo_nome" to "Nome del responsabile", "capo_ruolo" to "Ruolo del responsabile", "capo_telefono" to "Telefono del responsabile", "capo_email" to "Email del responsabile"),
    "Sala operativa" to listOf("gestore" to "Referente sala operativa", "telefono" to "Telefono sala operativa", "radio" to "Radio / canale"),
)

internal fun LazyListScope.cocDati(em: Em) {
    val c = em.dati
    item { Muted("Tocca un dato per cambiarlo.") }
    CAMPI_COC.forEach { (titolo, campi) ->
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconaTonda(when (titolo) { "Sede" -> Icons.Filled.Home; "Responsabile COC" -> Icons.Filled.Person; else -> Icons.Filled.Sensors }, Color(when (titolo) { "Sede" -> 0xFFFF6600; "Responsabile COC" -> 0xFF334155; else -> 0xFF0E8A8A }), 40.dp)
                    Text(titolo, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
                campi.forEach { (k, l) -> RigaCampo(l, if (k.startsWith("sede_l")) c.d(k)?.toString().orEmpty() else c.s(k)) { modificaDatoCoc(em, k, l) } }
            }
        }
    }
    item {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Numeri utili", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                IconButton({ modificaDatoCoc(em, "contatti", "Numeri utili") }) { Icon(Icons.Default.Edit, "Modifica numeri utili") }
            }
            c.list("contatti").forEach { k -> Text(k.s("nome").ifEmpty { "Numero" }); Muted(k.s("telefono")) }
        }
    }
    item { Panel { RigaCampo("Note per le squadre", c.s("note")) { modificaDatoCoc(em, "note", "Note per le squadre") } } }
}

private fun modificaDatoCoc(em: Em, k: String, label: String) {
    val c = em.dati
    val multi = k == "note" || k == "contatti"
    val iniziale = when (k) {
        "contatti" -> c.list("contatti").joinToString("\n") { (if (it.s("nome").isNotEmpty()) it.s("nome") + ": " else "") + it.s("telefono") }
        "sede_lat", "sede_lon" -> c.d(k)?.toString().orEmpty()
        else -> c.s(k)
    }
    em.mostra { chiudi ->
        CampoDialog(label, if (k == "contatti") "Uno per riga, nella forma «Nome: numero»." else "", iniziale, multi,
            tipo = when { k.endsWith("telefono") || k == "telefono" -> KeyboardType.Phone; k == "capo_email" -> KeyboardType.Email; k.startsWith("sede_l") -> KeyboardType.Decimal; else -> KeyboardType.Text },
            maiuscole = k in setOf("sede_nome", "capo_nome", "gestore"),
            onOk = { t ->
                val v: Any = when (k) {
                    "contatti" -> t.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { l ->
                        val i = l.lastIndexOf(':')
                        buildJsonObject { put("nome", if (i < 0) "" else l.take(i).trim()); put("telefono", if (i < 0) l else l.drop(i + 1).trim()) }
                    }
                    "sede_lat", "sede_lon" -> t.replace(',', '.').toDoubleOrNull() ?: return@CampoDialog
                    else -> t
                }
                em.esegui { Emergenze.coc(k to v) }
            }, onChiudi = chiudi)
    }
}

// ---------------------------------------------------------------- diario
internal fun LazyListScope.cocDiario(em: Em, filtroSq: String, onFiltro: (String) -> Unit) {
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({
                em.mostra { c -> ScegliDialog("Mostra le voci di", listOf("" to "Tutte le squadre") + em.squadre.map { it.s("id") to it.s("nome") }, filtroSq, onFiltro, c) }
            }, Modifier.weight(1f)) { Text(em.squadra(filtroSq)?.s("nome") ?: "Tutte le squadre", maxLines = 1) }
            ReportBtn(em)
        }
    }
    val voci = em.st.list("diario").filter { filtroSq.isEmpty() || it.s("sid") == filtroSq }.takeLast(300).reversed()
    if (voci.isEmpty()) item { Muted("Ancora nessun evento: qui compare ogni cambio di stato, postazione, dati, messaggi, richieste e presenze.") }
    var ultimo = ""
    voci.forEach { d ->
        val g = giorno(d.n("t") ?: 0)
        val titolo = if (g != ultimo) g else null
        ultimo = g
        item {
            Column {
                if (titolo != null) SectionTitle(titolo)
                Panel(padding = 12.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(d.s("squadra").ifEmpty { "COC" }, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                        Etichetta(if (d.s("chi") == "coc") "dal COC" else "dalla squadra", if (d.s("chi") == "coc") Color(0xFF64748B) else Color(0xFF1D4ED8))
                        Spacer(Modifier.weight(1f))
                        Muted(ora(d.n("t") ?: 0))
                    }
                    Text(d.s("testo"), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    item {
        Panel {
            Text("Fine dell'evento", fontWeight = FontWeight.SemiBold)
            Muted("Azzera diario, messaggi, richieste e presenze. Prima ne salva una copia sul server; squadre e postazioni restano.")
            OutlinedButton({
                em.mostra { c -> ConfermaDialog("Concludi evento", "Azzerare diario, messaggi, richieste e presenze? Il server ne tiene una copia.", "Concludi", true, { em.esegui { Emergenze.concludiEvento() } }, c) }
            }, Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Concludi evento") }
        }
    }
}

@Composable
private fun ReportBtn(em: Em) {
    val ctx = LocalContext.current
    Button({ share(ctx, reportTesto(em)) }) { Text("Report") }
}

/** Report di fine evento in testo semplice, da condividere o incollare. */
private fun reportTesto(em: Em): String = buildString {
    val sq = em.squadre
    appendLine("REPORT EVENTO · CastelSafe Protezione Civile")
    appendLine("Stampato il ${ora(adesso())}")
    appendLine()
    appendLine("Squadre: ${sq.size} · Persone: ${sq.sumOf { it.strs("membri").size }} · Mezzi: ${sq.sumOf { it.strs("mezzi").size }} · Richieste: ${em.richieste.size}")
    sq.sortedBy { it.s("nome") }.forEach { s ->
        appendLine("\n• ${s.s("nome")} (${Emergenze.statiNomi[s.s("stato")]}) — ${em.nomePost(s.s("postazione_id"))}")
        appendLine("  Capo: ${s.s("capo").ifEmpty { "—" }} ${s.s("telefono")}")
        appendLine("  Persone: ${s.strs("membri").joinToString(", ").ifEmpty { "—" }}")
        appendLine("  Mezzi: ${s.strs("mezzi").joinToString(", ").ifEmpty { "—" }} · Attrezzi: ${s.strs("attrezzi").joinToString(", ").ifEmpty { "—" }}")
    }
    appendLine("\nPRESENZE")
    em.presenze.sortedBy { it.n("entrata") }.forEach { p ->
        val e = p.n("entrata") ?: 0; val u = p.n("uscita")
        appendLine("${p.s("nome")} (${em.squadra(p.s("sid"))?.s("nome") ?: "—"}): ${ora(e)} → ${u?.let { ora(it) } ?: "in servizio"} · ${durata((u ?: adesso()) - e)}")
    }
    appendLine("\nRICHIESTE")
    em.richieste.forEach { r -> appendLine("${ora(r.n("t") ?: 0)} ${r.s("squadra")}: ${Emergenze.richiesteNomi[r.s("tipo")]} ${r.s("testo")} — ${r.n("gestita")?.let { "presa in carico ${ora(it)}" } ?: "NON gestita"}") }
    appendLine("\nDIARIO")
    em.st.list("diario").forEach { d -> appendLine("${ora(d.n("t") ?: 0)} ${d.s("squadra").ifEmpty { "COC" }}: ${d.s("testo")}") }
}
