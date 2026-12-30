package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andreadp271.castelsafe.data.Config
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun JsonObject.aperta() = this["gestita"].let { it == null || it is JsonNull }

/** Richieste delle squadre ancora da prendere in carico: stanno in cima a ogni scheda del COC. */
internal fun LazyListScope.richiesteAperte(em: Em) {
    turniAperti(em)
    // i rientri prima: la squadra ha finito e aspetta di sapere dove andare
    items(em.richieste.filter { it.aperta() }.sortedByDescending { it.s("tipo") == "rientro" }, key = { "r" + it.s("id") }) { r ->
        val sq = em.squadra(r.s("sid"))
        val rosso = MaterialTheme.colorScheme.error
        if (r.s("tipo") == "rientro") { RientroCard(em, r, sq); return@items }
        Scheda(rosso) {
            TestataScheda(ic("campana"), rosso, em.richLabel(r),
                "${sq?.nome() ?: r.s("squadra")} · ${ora(r.n("t") ?: 0)} (${fa(r.n("t") ?: 0)})") {
                if (sq != null && sq.s("telefono").isNotEmpty()) ChiamaBtn(sq.s("telefono"), "Chiama il capo di ${sq.nome()}")
            }
            if (r.s("testo").isNotEmpty()) Text(r.s("testo"), style = MaterialTheme.typography.bodyMedium)
            if (r.s("tipo") == "postazione") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ em.esegui { Emergenze.esito(r.s("id"), true) } }, Modifier.weight(1f)) { Icon(ic("check"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Conferma") }
                OutlinedButton({ em.esegui { Emergenze.esito(r.s("id"), false) } }, Modifier.weight(1f)) { Text("Rifiuta") }
            } else Button({ em.esegui { Emergenze.gestita(r.s("id")) } }, Modifier.fillMaxWidth()) {
                Icon(ic("check"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Presa in carico")
            }
        }
    }
}

/** «<squadra> ha concluso»: il COC decide dove mandarla: prima la sede COC, poi le postazioni, poi un'altra emergenza (★ se la squadra è tra le consigliate). */
@Composable
private fun RientroCard(em: Em, r: JsonObject, sq: JsonObject?) {
    val verde = Color(0xFF15803D)
    val sid = r.s("id")
    val allaSede = sq?.s("postazione_id") == "coc"
    Scheda(verde) {
        TestataScheda(ic("check"), verde, "${sq?.nome() ?: r.s("squadra")} ha concluso", "${ora(r.n("t") ?: 0)} · ${fa(r.n("t") ?: 0)} · ${em.nomePost(sq?.s("postazione_id"))}") {
            if (sq != null && sq.s("telefono").isNotEmpty()) ChiamaBtn(sq.s("telefono"), "Chiama il capo di ${sq.nome()}")
        }
        Text("Dove la mandi?", fontWeight = FontWeight.Bold)
        if (!allaSede) Button({ em.esegui { Emergenze.rientro(sid, "coc") } }, Modifier.fillMaxWidth()) { Icon(ic("casa"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Rientra alla sede COC") }
        OutlinedButton({
            val suggerite = em.segnAperte.filter { g -> g.list("suggerimenti").any { it.s("sid") == sq?.s("id") } }.map { it.s("id") }.toSet()
            val post = em.postazioni.filter { it.s("id") != "coc" && it.s("id") != sq?.s("postazione_id") }
            val segn = em.segnAperte.filter { it.s("id") != sq?.s("postazione_id") }
            em.mostra { c ->
                ScegliDialog("Dove la mandi?",
                    post.map { it.s("id") to "Postazione · ${it.s("nome")}" } + segn.map { it.s("id") to ((if (it.s("id") in suggerite) "★ " else "") + "${gcol(it.s("gravita")).nome} · ${it.segnNome()}") },
                    onScelta = { dest -> em.esegui { Emergenze.rientro(sid, dest) }; em.avviso("Squadra mandata.") }, onChiudi = c)
            }
        }, Modifier.fillMaxWidth()) { Text(if (allaSede) "Manda in una postazione o su un'emergenza…" else "Oppure manda altrove…") }
    }
}

// ---------------------------------------------------------------- squadre
private val scartate = mutableStateListOf<String>() // fuori servizio per cui il COC ha detto «Non ora» (solo finché l'app resta aperta)

internal fun LazyListScope.cocSquadre(em: Em, filtro: String, onFiltro: (String) -> Unit) {
    val sq = em.squadre
    // una squadra fuori servizio non serve più nell'elenco: si propone di archiviarla
    items(sq.filter { it.stato() == "fuori" && it.s("id") !in scartate }, key = { "arch-" + it.s("id") }) { s ->
        Scheda(padding = 14.dp) {
            TestataScheda(ic("archivio"), MaterialTheme.colorScheme.onSurfaceVariant, "${s.nome()} è fuori servizio", "Archiviarla? Esce da elenco e mappa; si può ripristinare.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ em.mostra { c -> ConfermaDialog("Archivia squadra", "Archiviare ${s.nome()}? Esce dall'elenco e dalla mappa e il codice smette di valere; dati e diario restano e si può ripristinare.", "Archivia", false, { em.esegui { Emergenze.squadraArchivia(s.s("id")) } }, c) } }) { Text("Archivia") }
                OutlinedButton({ scartate.add(s.s("id")) }) { Text("Non ora") }
            }
        }
    }
    item(key = "riepilogo") { Riepilogo(em, filtro, onFiltro) }
    item(key = "azioni") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({ em.wizard(true) },Modifier.weight(1f)) { Icon(ic("piu"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Nuova squadra", maxLines = 1) }
            OutlinedButton({ messaggio(em, null) }, Modifier.weight(1f)) { Icon(ic("msg"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Messaggio a tutte", maxLines = 1) }
        }
    }
    val ult = em.messaggi.takeLast(3).reversed()
    if (ult.isNotEmpty()) item(key = "messaggi") {
        Panel {
            Text("Ultimi messaggi inviati", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ult.forEach { m ->
                val a = m.s("a")
                val letti = m.obj("letti")?.keys.orEmpty().count { em.squadra(it) != null }
                val stato = if (a.isNotEmpty()) (if (m.obj("letti")?.containsKey(a) == true) "ricevuto" else "non ancora letto") else "letto da $letti su ${sq.size}"
                Column(Modifier.padding(top = 8.dp)) {
                    Text(m.s("testo"), style = MaterialTheme.typography.bodyMedium)
                    Muted("${ora(m.n("t") ?: 0)} · ${if (a.isEmpty()) "a tutte" else em.squadra(a)?.nome() ?: em.archiviate.firstOrNull { it.s("id") == a }?.let { "${it.nome()} (archiviata)" } ?: "squadra eliminata"} · $stato")
                }
            }
        }
    }
    // per stato (intervento, trasferimento, disponibili, fuori servizio), poi la più recente in alto
    val ordine = listOf("impegnata", "trasferimento", "disponibile", "fuori")
    val elenco = sq.sortedWith(compareBy<JsonObject> { ordine.indexOf(it.stato()).let { i -> if (i < 0) 9 else i } }
        .thenByDescending { it.n("aggiornata") ?: 0L }.thenBy { it.nome().lowercase() }).filter {
        filtro.isEmpty() || if (filtro == "silenti") it.silente() else it.stato() == filtro
    }
    if (filtro.isNotEmpty()) item(key = "filtro") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Muted("${elenco.size} ${if (filtro == "silenti") "senza notizie" else (Emergenze.statiNomi[filtro] ?: filtro).lowercase()}", Modifier.weight(1f).padding(start = 4.dp))
            TextButton({ onFiltro("") }) { Text("Mostra tutte") }
        }
    }
    if (elenco.isEmpty()) item(key = "vuoto") { Muted(if (filtro.isNotEmpty()) "Nessuna squadra con questo filtro." else "Nessuna squadra: creane una con «Nuova squadra».", Modifier.padding(4.dp)) }
    items(elenco, key = { it.s("id") }) { SquadraCard(em, it) }
    if (em.archiviate.isNotEmpty()) item(key = "archiviate") { Archiviate(em) }
}

/** Squadre archiviate (al posto dell'eliminazione): fuori da liste e mappa, si possono ripristinare. */
@Composable
private fun Archiviate(em: Em) {
    var aperto by rememberSaveable { mutableStateOf(false) }
    val a = em.archiviate.sortedByDescending { it.n("archiviata") ?: 0L }
    Panel(onClick = { aperto = !aperto }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(ic("archivio"), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text("Archiviate (${a.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Muted("Squadre tolte dall'elenco: si possono ripristinare")
            }
            Icon(ic("giu"), if (aperto) "Chiudi" else "Apri", Modifier.size(20.dp).rotate(if (aperto) 180f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (aperto) a.forEach { s ->
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.nome(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    val n = s.strs("membri").size
                    Muted(listOf(s.s("provenienza"), "$n ${if (n == 1) "persona" else "persone"}", "archiviata ${ora(s.n("archiviata") ?: 0)}").filter { it.isNotEmpty() }.joinToString(" · "))
                }
                TextButton({ em.esegui { Emergenze.squadraRipristina(s.s("id")) } }) { Text("Ripristina") }
            }
        }
    }
}

/** Conteggio delle squadre per stato (toccabile come filtro), persone, mezzi e squadre senza notizie. */
@Composable
private fun Riepilogo(em: Em, filtro: String, onFiltro: (String) -> Unit) {
    val sq = em.squadre
    val inServ = em.presenze.count { it["uscita"] == null || it["uscita"] is JsonNull }
    val zitte = sq.count { it.silente() }
    Panel(padding = 12.dp) {
        STATI_ORDINE.chunked(2).forEach { riga ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                riga.forEach { k ->
                    val c = statoColore(k); val sel = filtro == k
                    Surface(
                        { onFiltro(if (sel) "" else k) }, Modifier.weight(1f).padding(bottom = 8.dp), shape = RoundedCornerShape(12.dp),
                        color = if (sel) c.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (sel) BorderStroke(1.5.dp, c) else null,
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Dot(c, 10)
                            Text(sq.count { it.stato() == k }.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(Emergenze.statiNomi[k] ?: k, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Muted("${sq.sumOf { it.strs("membri").size }} persone · $inServ in servizio · ${sq.sumOf { it.strs("mezzi").size }} mezzi", Modifier.padding(horizontal = 4.dp))
        if (zitte > 0) {
            val err = MaterialTheme.colorScheme.error
            Surface({ onFiltro(if (filtro == "silenti") "" else "silenti") }, Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(12.dp),
                color = err.copy(alpha = if (filtro == "silenti") 0.18f else 0.08f), contentColor = err) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(ic("orologio"), null, Modifier.size(18.dp))
                    Text("$zitte senza notizie da oltre 30 min", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(if (filtro == "silenti") "Tutte" else "Mostra", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SquadraCard(em: Em, s: JsonObject) {
    var aperta by rememberSaveable(s.s("id")) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val p = em.postazione(s.s("postazione_id"))
    val visto = em.st.obj("visto")?.get(s.s("id"))?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() }
    val inLinea = visto != null && adesso() - visto < 20
    val zitta = s.silente()
    Scheda(onClick = { aperta = !aperta }, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Dot(statoColore(s.stato()), 12)
            Column(Modifier.weight(1f)) {
                Text(s.nome(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Muted(listOfNotNull(Emergenze.statiNomi[s.stato()], p?.s("nome") ?: "senza postazione").joinToString(" · "))
                s.n("aggiornata")?.let {
                    Text("aggiornata ${fa(it)}" + if (inLinea) " · in linea" else "", style = MaterialTheme.typography.bodySmall,
                        color = if (zitta) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (zitta) FontWeight.SemiBold else null)
                }
            }
            if (s.s("telefono").isNotEmpty()) ChiamaBtn(s.s("telefono"), "Chiama il capo di ${s.nome()}")
            Icon(ic("giu"), if (aperta) "Chiudi" else "Apri", Modifier.size(22.dp).rotate(if (aperta) 180f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (aperta) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ em.cambiaStato(s) }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Stato", maxLines = 1) }
                if (s.stato() != "fuori") FilledTonalButton({ em.cambiaPostazione(s) }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Postazione", maxLines = 1) }
                FilledTonalButton({ messaggio(em, s) }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Messaggio", maxLines = 1) }
            }
            Column {
                CAMPI_SQ.keys.forEach { k -> RigaCampo(CAMPI_SQ[k]!!, s.campo(k)) { em.modificaCampo(s, k) } }
                RigaCampo("Turno", s.turnoRiga()) { modificaTurno(em, s) }
                s.obj("gps")?.let { RigaCampo("GPS", "inviato ${fa(it.n("t") ?: 0)}" + (it.n("acc")?.takeIf { a -> a > 0 }?.let { a -> " · ±$a m" } ?: "")) }
            }
            PresenzeBox(em, s)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("Codice", Modifier.padding(end = 8.dp))
                Text(s.s("codice"), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                val lat = p?.d("lat"); val lon = p?.d("lon")
                if (lat != null && lon != null) IconButton({ navigateTo(ctx, lat, lon, p.s("nome")) }) { Icon(ic("naviga"), "Naviga alla postazione") }
                IconButton({ invitoQr(em, s) }) { Icon(ic("qr"), "QR d'invito", Modifier.size(22.dp)) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Altre azioni") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Nuovo codice di accesso") }, {
                            menu = false
                            em.mostra { c -> ConfermaDialog("Nuovo codice", "La squadra ${s.nome()} dovrà rientrare con il nuovo codice. Procedere?", "Genera", true, { em.esegui { Emergenze.nuovoCodice(s.s("id")) } }, c) }
                        }, leadingIcon = { Icon(ic("chiave"), null) })
                        DropdownMenuItem({ Text("Archivia squadra") }, {
                            menu = false
                            em.mostra { c ->
                                ConfermaDialog("Archivia squadra", "Archiviare ${s.nome()}? Esce dall'elenco e dalla mappa, chi è in servizio risulta uscito e il codice d'accesso smette di funzionare. " +
                                    "Dati e diario restano: si può ripristinare da «Archiviate», in fondo alla lista.", "Archivia", false, { em.esegui { Emergenze.squadraArchivia(s.s("id")) } }, c)
                            }
                        }, leadingIcon = { Icon(ic("archivio"), null) })
                    }
                }
            }
        }
    }
}

/** Messaggio del COC: a una squadra o (s == null) a tutte. */
internal fun messaggio(em: Em, s: JsonObject?) = em.mostra { chiudi ->
    var t by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = chiudi, title = { Text(if (s == null) "Messaggio a tutte le squadre" else "Messaggio a ${s.nome()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, label = { Text("Testo") })
                Muted("Messaggi pronti")
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { MSG_PRONTI.forEach { m -> SuggestionChip({ t = m }, { Text(m) }) } }
            }
        },
        confirmButton = { TextButton({ em.esegui { Emergenze.messaggio(s?.s("id"), t.trim()) }; chiudi() }, enabled = t.isNotBlank()) { Text("Invia") } },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

// ---------------------------------------------------------------- postazioni
internal fun LazyListScope.cocPostazioni(em: Em, vaiAllaMappa: () -> Unit) {
    item(key = "nuova") {
        FilledTonalButton(vaiAllaMappa) { Icon(ic("piu"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Aggiungi dalla mappa") }
    }
    items(em.postazioni, key = { "p" + it.s("id") }) { p ->
        val dentro = em.squadre.filter { it.s("postazione_id") == p.s("id") }
        val coc = p.s("id") == "coc"
        val ctx = LocalContext.current
        val lat = p.d("lat"); val lon = p.d("lon")
        Scheda(padding = 14.dp) {
            val persone = dentro.sumOf { it.strs("membri").size }
            TestataPost(p, p.s("nome"),
                (if (coc) "Sede COC · " else "") + if (dentro.isEmpty()) "nessuna squadra" else "${dentro.size} ${if (dentro.size == 1) "squadra" else "squadre"} · $persone ${if (persone == 1) "persona" else "persone"}") {
                if (lat != null && lon != null) IconButton({ navigateTo(ctx, lat, lon, p.s("nome")) }) { Icon(ic("naviga"), "Naviga a ${p.s("nome")}", tint = MaterialTheme.colorScheme.primary) }
                if (!coc) IconButton({ modificaPostazione(em, p) }) { Icon(ic("modifica"), "Modifica ${p.s("nome")}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (p.s("fdo").isNotEmpty()) Surface(Modifier.padding(start = 52.dp), color = Color(0xFF1E3A8A), contentColor = Color.White, shape = RoundedCornerShape(6.dp)) {
                Text(p.s("fdo"), Modifier.padding(horizontal = 7.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            if (p.s("note").isNotEmpty()) Muted(p.s("note"), Modifier.padding(start = 52.dp))
            if (dentro.isNotEmpty()) Riquadro {
                dentro.forEachIndexed { i, s ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    RigaSquadra(em, s)
                }
            }
            RegistroPost(em, p)
        }
    }
    val senza = em.squadre.filter { it.s("postazione_id").isEmpty() }
    val fuori = senza.count { it.stato() == "fuori" }
    if (senza.isNotEmpty()) item(key = "senza") {
        Scheda(padding = 14.dp) {
            // le fuori servizio non si assegnano: non contano tra quelle «da assegnare»
            TestataScheda(ic("pin"), MaterialTheme.colorScheme.onSurfaceVariant, "Senza postazione",
                listOfNotNull(if (senza.size - fuori > 0) "${senza.size - fuori} da assegnare" else null, if (fuori > 0) "$fuori fuori servizio" else null).joinToString(" · "))
            Riquadro { senza.forEachIndexed { i, s -> if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant); RigaSquadra(em, s) } }
        }
    }
}

/** Registro della postazione: chi è stato assegnato, chi l'ha raggiunta, chi se n'è andato (dal diario, più recenti in alto). */
@Composable
private fun RegistroPost(em: Em, p: JsonObject) {
    val id = p.s("id")
    var aperto by rememberSaveable(id) { mutableStateOf(false) }
    val ev = buildList {
        em.st.list("diario").forEach { d ->
            val t = d.n("t") ?: 0L; val nome = d.s("squadra").ifEmpty { "—" }; val post = d.obj("post")
            if (post?.s("a") == id) add(t to "$nome assegnata" + post.s("da").takeIf { it.isNotEmpty() }?.let { " · da ${em.nomePost(it)}" }.orEmpty())
            if (post?.s("da") == id) add(t to "$nome " + (post.s("a").takeIf { it.isNotEmpty() }?.let { "partita verso ${em.nomePost(it)}" } ?: "uscita dalla postazione"))
            if (d.s("arrivo") == id) add(t to "$nome ha raggiunto la postazione")
        }
    }.sortedByDescending { it.first }
    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    TextButton({ aperto = !aperto }) { Text("Registro (${ev.size})" + if (aperto) " ▴" else " ▾") }
    if (aperto) {
        if (ev.isEmpty()) Muted("Ancora nessun movimento.")
        ev.forEach { (t, testo) -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Muted(ora(t)); Text(testo, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall) } }
    }
}

/** Squadra dentro una postazione: stato, nome, persone, sposta e chiama. */
@Composable
private fun RigaSquadra(em: Em, s: JsonObject) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Dot(statoColore(s.stato()), 10)
        Column(Modifier.weight(1f)) {
            Text(s.nome(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val n = s.strs("membri").size
            Muted("${Emergenze.statiNomi[s.stato()]} · $n ${if (n == 1) "persona" else "persone"}")
        }
        if (s.stato() != "fuori") IconButton({ em.cambiaPostazione(s) }, Modifier.size(40.dp)) { Icon(ic("pin"), "Sposta ${s.nome()}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (s.s("telefono").isNotEmpty()) ChiamaBtn(s.s("telefono"), "Chiama ${s.nome()}", Modifier.size(40.dp))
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
    var fdo by remember { mutableStateOf(p?.s("fdo").orEmpty()) }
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
                Muted("Presidiata da")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(fdo.isEmpty(), { fdo = "" }, { Text("Nessuna") })
                    FDO.forEach { f -> FilterChip(fdo == f, { fdo = f }, { Text(f) }) }
                }
                Muted("Colore")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORI.forEach { c ->
                        Box(Modifier.size(32.dp).clip(CircleShape).clickable { col = c }, contentAlignment = Alignment.Center) {
                            Surface(Modifier.fillMaxSize(), shape = CircleShape, color = colore(c)) { }
                            if (c == col) Icon(ic("check"), "Scelto", Modifier.size(18.dp), tint = Color.White)
                        }
                    }
                }
                Muted("Icona")
                val nomi = em.st.strs("icone").ifEmpty { NOMI_ICONE.keys.toList() }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    nomi.forEach { i -> FilterChip(i == icona, { icona = i }, { Text(NOMI_ICONE[i] ?: i) }, leadingIcon = { Icon(ic(i), null, Modifier.size(18.dp)) }) }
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
                    Emergenze.postazione(p?.s("id"), "nome" to nome, "note" to note, "lat" to lat.replace(',', '.').toDouble(), "lon" to lon.replace(',', '.').toDouble(), "colore" to col, "icona" to icona, "fdo" to fdo)
                }
                chiudi()
            }, enabled = ok) { Text("Salva") }
        },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

// ---------------------------------------------------------------- dati del COC
private class Blocco(val titolo: String, val icona: String, val colore: Long, val campi: List<Pair<String, String>>)

private val BLOCCHI_COC = listOf(
    Blocco("Sala operativa", "radio", 0xFF0E8A8A, listOf("gestore" to "Referente", "telefono" to "Telefono", "radio" to "Radio / canale")),
    Blocco("Responsabile COC", "persona", 0xFF64748B, listOf("capo_nome" to "Nome", "capo_ruolo" to "Ruolo", "capo_telefono" to "Telefono", "capo_email" to "Email")),
    Blocco("Sede", "casa", 0xFFFF6600, listOf("sede_nome" to "Nome", "sede_indirizzo" to "Indirizzo", "sede_lat" to "Latitudine", "sede_lon" to "Longitudine")),
)

private fun JsonObject.datoCoc(k: String) = if (k.startsWith("sede_l")) d(k)?.toString().orEmpty() else s(k)

internal fun LazyListScope.cocDati(em: Em) {
    val c = em.dati
    BLOCCHI_COC.forEach { b ->
        item(key = b.titolo) {
            Scheda(padding = 14.dp) {
                TestataScheda(ic(b.icona), Color(b.colore), b.titolo) {
                    TextButton({ modificaBlocco(em, b) }) { Text("Modifica") }
                }
                Column(Modifier.padding(start = 52.dp)) { b.campi.forEach { (k, l) -> RigaCampo(l, c.datoCoc(k)) } }
            }
        }
    }
    item(key = "contatti") {
        Scheda(padding = 14.dp) {
            TestataScheda(ic("phone"), MaterialTheme.colorScheme.primary, "Numeri utili", "Li vedono anche le squadre") {
                TextButton({ modificaDatoCoc(em, "contatti", "Numeri utili") }) { Text("Modifica") }
            }
            val k = c.list("contatti")
            Column(Modifier.padding(start = 52.dp)) {
                if (k.isEmpty()) Muted("Nessun numero inserito.")
                k.forEach { RigaCampo(it.s("nome").ifEmpty { "Numero" }, it.s("telefono")) }
            }
        }
    }
    item(key = "fdo") {
        Scheda(padding = 14.dp) {
            TestataScheda(ic("protezione"), Color(0xFF1E3A8A), "Forze dell'ordine", "Caserme e comandanti · li vede solo il COC") {
                TextButton({ modificaDatoCoc(em, "fdo_contatti", "Contatti forze dell'ordine") }) { Text("Modifica") }
            }
            val k = c.list("fdo_contatti")
            Column(Modifier.padding(start = 52.dp)) {
                if (k.isEmpty()) Muted("Nessun contatto inserito.")
                k.forEach { x -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { RigaCampo(x.s("nome").ifEmpty { "Numero" }, x.s("telefono")) }; if (x.s("telefono").isNotEmpty()) ChiamaBtn(x.s("telefono"), "Chiama ${x.s("nome")}") } }
            }
        }
    }
    item(key = "note") {
        Scheda(padding = 14.dp) {
            TestataScheda(ic("doc"), Color(0xFFCA8A04), "Note per le squadre") {
                TextButton({ modificaDatoCoc(em, "note", "Note per le squadre") }) { Text("Modifica") }
            }
            Text(c.s("note").ifEmpty { "Nessuna nota." }, Modifier.padding(start = 52.dp), style = MaterialTheme.typography.bodyMedium,
                color = if (c.s("note").isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Un'unica finestra con tutti i campi di un blocco; salva solo quelli cambiati. */
private fun modificaBlocco(em: Em, b: Blocco) = em.mostra { chiudi ->
    val c = em.dati
    val valori = remember { mutableStateMapOf<String, String>().apply { b.campi.forEach { (k, _) -> put(k, c.datoCoc(k)) } } }
    AlertDialog(
        onDismissRequest = chiudi, title = { Text(b.titolo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                b.campi.forEach { (k, l) ->
                    OutlinedTextField(valori[k].orEmpty(), { valori[k] = it }, Modifier.fillMaxWidth(), label = { Text(l) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = when { k.endsWith("telefono") -> KeyboardType.Phone; k == "capo_email" -> KeyboardType.Email; k.startsWith("sede_l") -> KeyboardType.Decimal; else -> KeyboardType.Text },
                            capitalization = if (k in setOf("sede_nome", "capo_nome", "gestore", "capo_ruolo")) KeyboardCapitalization.Words else KeyboardCapitalization.Sentences,
                        ))
                }
            }
        },
        confirmButton = {
            TextButton({
                val cambiati = b.campi.map { it.first }.filter { k -> valori[k].orEmpty().trim() != c.datoCoc(k) }.mapNotNull { k ->
                    val v = valori[k].orEmpty().trim()
                    if (k.startsWith("sede_l")) (v.replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null).let { k to it } else k to v
                }
                if (cambiati.isNotEmpty()) em.esegui { Emergenze.coc(*cambiati.toTypedArray()) }
                chiudi()
            }) { Text("Salva") }
        },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

private fun modificaDatoCoc(em: Em, k: String, label: String) {
    val c = em.dati
    val elenco = k == "contatti" || k == "fdo_contatti"
    val iniziale = if (elenco) c.list(k).joinToString("\n") { (if (it.s("nome").isNotEmpty()) it.s("nome") + ": " else "") + it.s("telefono") } else c.s(k)
    em.mostra { chiudi ->
        CampoDialog(label, if (elenco) "Uno per riga, nella forma «Nome: numero»." else "", iniziale, multiriga = true,
            onOk = { t ->
                val v: Any = if (elenco) t.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { l ->
                    val i = l.lastIndexOf(':')
                    buildJsonObject { put("nome", if (i < 0) "" else l.take(i).trim()); put("telefono", if (i < 0) l else l.drop(i + 1).trim()) }
                } else t
                em.esegui { Emergenze.coc(k to v) }
            }, onChiudi = chiudi)
    }
}

// ---------------------------------------------------------------- diario
internal fun LazyListScope.cocDiario(em: Em, filtroSq: String, onFiltro: (String) -> Unit) {
    item(key = "filtri") {
        val ctx = LocalContext.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filtroSq.isNotEmpty(), {
                em.mostra { c -> ScegliDialog("Mostra le voci di", listOf("" to "Tutte le squadre") + em.squadre.sortedBy { it.nome().lowercase() }.map { it.s("id") to it.nome() }, filtroSq, onFiltro, c) }
            }, { Text(em.squadra(filtroSq)?.nome() ?: "Tutte le squadre", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                Modifier.weight(1f, fill = false),
                trailingIcon = { Icon(ic("giu"), null, Modifier.size(18.dp)) })
            Spacer(Modifier.weight(0.01f))
            TextButton({ share(ctx, reportTesto(em)) }) { Icon(ic("stampa"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Report") }
        }
    }
    val voci = em.st.list("diario").filter { filtroSq.isEmpty() || it.s("sid") == filtroSq }.takeLast(300).reversed()
    if (voci.isEmpty()) item(key = "vuoto") { Muted("Ancora nessun evento: qui compare ogni cambio di stato, postazione, dati, messaggi, richieste e presenze.", Modifier.padding(4.dp)) }
    voci.groupBy { giorno(it.n("t") ?: 0) }.forEach { (g, gruppo) ->
        item(key = "g$g") { SectionTitle(g) }
        item(key = "v$g") {
            Panel(padding = 0.dp) {
                gruppo.forEachIndexed { i, d ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    VoceDiario(em, d)
                }
            }
        }
    }
    item(key = "fine") {
        Scheda(padding = 14.dp) {
            TestataScheda(ic("pericolo"), MaterialTheme.colorScheme.error, "Fine dell'evento", "Azzera diario, messaggi, richieste e presenze dopo averne salvato una copia sul server. Squadre e postazioni restano.")
            OutlinedButton({
                em.mostra { c -> ConfermaDialog("Concludi evento", "Azzerare diario, messaggi, richieste e presenze, archiviare tutte le squadre ed eliminare le postazioni (il COC resta)? Il server ne tiene una copia.", "Concludi", true, { em.esegui { Emergenze.concludiEvento() } }, c) }
            }, Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))) { Text("Concludi evento") }
        }
    }
}

@Composable
private fun VoceDiario(em: Em, d: JsonObject) {
    val daSquadra = d.s("chi") != "coc"
    val sq = em.squadra(d.s("sid"))
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(ora(d.n("t") ?: 0), Modifier.width(40.dp).padding(top = 1.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sq != null) Dot(statoColore(sq.stato()), 8)
                Text(sq?.nome() ?: d.s("squadra").ifEmpty { "COC" }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (daSquadra) Etichetta("dalla squadra", Color(0xFF2563EB))
            }
            Text(d.s("testo"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (d.s("operatore").isNotEmpty()) Muted("da ${d.s("operatore")}")
        }
    }
}

/** Report di fine evento in testo semplice, da condividere o incollare. */
private fun reportTesto(em: Em): String = buildString {
    val sq = em.squadre
    appendLine("REPORT EVENTO · CastelSafe Protezione Civile")
    appendLine("Stampato il ${ora(adesso())}")
    appendLine()
    appendLine("Squadre: ${sq.size} · Persone: ${sq.sumOf { it.strs("membri").size }} · Mezzi: ${sq.sumOf { it.strs("mezzi").size }} · Richieste: ${em.richieste.size}")
    sq.sortedBy { it.nome() }.forEach { s ->
        appendLine("\n• ${s.nome()} (${Emergenze.statiNomi[s.s("stato")]}) — ${em.nomePost(s.s("postazione_id"))}")
        appendLine("  Capo: ${s.s("capo").ifEmpty { "—" }} ${s.s("telefono")}")
        appendLine("  Persone: ${s.strs("membri").joinToString(", ").ifEmpty { "—" }}")
        appendLine("  Mezzi: ${s.strs("mezzi").joinToString(", ").ifEmpty { "—" }} · Attrezzi: ${s.strs("attrezzi").joinToString(", ").ifEmpty { "—" }}")
    }
    appendLine("\nPRESENZE")
    em.presenze.sortedBy { it.n("entrata") }.forEach { p ->
        val e = p.n("entrata") ?: 0; val u = p.n("uscita")
        appendLine("${p.s("nome")} (${em.squadra(p.s("sid"))?.nome() ?: "—"}): ${ora(e)} → ${u?.let { ora(it) } ?: "in servizio"} · ${durata((u ?: adesso()) - e)}")
    }
    appendLine("\nRICHIESTE")
    em.richieste.forEach { r -> appendLine("${ora(r.n("t") ?: 0)} ${r.s("squadra")}: ${em.richLabel(r)} ${r.s("testo")} — ${r.n("gestita")?.let { "${r.s("esito").ifEmpty { "presa in carico" }} ${ora(it)}" } ?: "NON gestita"}") }
    appendLine("\nDIARIO")
    em.st.list("diario").forEach { d -> appendLine("${ora(d.n("t") ?: 0)} ${d.s("squadra").ifEmpty { "COC" }}: ${d.s("testo")}") }
}
