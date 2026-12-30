package io.github.andreadp271.castelsafe.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.andreadp271.castelsafe.data.Alarm
import io.github.andreadp271.castelsafe.data.Level
import io.github.andreadp271.castelsafe.data.Modo
import io.github.andreadp271.castelsafe.data.Notifier
import io.github.andreadp271.castelsafe.data.NotifySettings
import io.github.andreadp271.castelsafe.data.Stations
import io.github.andreadp271.castelsafe.data.SuonoAllarme
import io.github.andreadp271.castelsafe.data.Voce

/** Pagine del wizard in cui si compilano le impostazioni di notifica (le stesse di Opzioni › Notifiche). */
internal enum class PassoNotifiche { MODI, PERMESSI, ALLERTA, SENSORI, AVVISI, TEMPORALI, ALLARME, QUIETE, RIEPILOGO }

@Composable
internal fun PassoNotificheContenuto(passo: PassoNotifiche, pagina: Int) {
    val ctx = LocalContext.current
    val s = remember { NotifySettings(ctx) }
    when (passo) {
        PassoNotifiche.MODI -> SpiegaModi()
        PassoNotifiche.PERMESSI -> PermessiNotifiche()
        PassoNotifiche.ALLERTA -> PassoVoci(s, listOf(Voce.ALLERTA to null), provaDi = Voce.ALLERTA)
        PassoNotifiche.SENSORI -> PassoSensori(s)
        PassoNotifiche.AVVISI -> PassoVoci(s, listOf(Voce.AVVISI to "Chiusure di strade e aree, divieti e pericoli", Voce.COMUNICAZIONI to "Messaggi diretti della Protezione Civile"))
        PassoNotifiche.TEMPORALI -> PassoVoci(s, listOf(Voce.TEMPORALI to "Celle temporalesche in avvicinamento", Voce.TEMPORALI_INFO to "Cella forte entro 30 km: più in anticipo ma meno certo"), provaDi = Voce.TEMPORALI,
            nota = "Il servizio che invia gli avvisi sui temporali è ancora in prova: le notifiche arriveranno quando sarà attivato, con le scelte che fai qui.")
        PassoNotifiche.ALLARME -> PassoAllarme(s)
        PassoNotifiche.QUIETE -> PassoQuiete(s)
        PassoNotifiche.RIEPILOGO -> PassoRiepilogo(s, pagina)
    }
}

/** La differenza tra i quattro modi, prima di chiedere di sceglierli. */
@Composable
private fun SpiegaModi() {
    val voci = listOf(
        Modo.NO to "Non ricevi niente.",
        Modo.SILENZIOSA to "Compare solo nella tendina delle notifiche: nessun suono, nessuna vibrazione.",
        Modo.SUONO to "Suono e vibrazione normali di una notifica. Segue il telefono: se è in silenzioso, o con «Non disturbare», non suona.",
        Modo.ALLARME to "Una sirena forte che suona anche con il telefono in silenzioso, finché non la fermi (al massimo un minuto). Per le cose davvero gravi, come un'allerta rossa.",
    )
    Panel {
        voci.forEachIndexed { i, (m, testo) ->
            Row(Modifier.padding(top = if (i > 0) 14.dp else 0.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.padding(end = 12.dp).width(76.dp)) { ModoPill(m) }
                Text(testo, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun PermessiNotifiche() {
    val ctx = LocalContext.current
    var canNotify by remember { mutableStateOf(Notifier.canNotify(ctx)) }
    var battery by remember { mutableStateOf(Notifier.batteryUnrestricted(ctx)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { canNotify = Notifier.canNotify(ctx); battery = Notifier.batteryUnrestricted(ctx) } }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canNotify = it }
    Panel {
        StatusLine(canNotify, if (canNotify) "Notifiche consentite" else "Notifiche bloccate: non riceverai nessun avviso")
        if (!canNotify) Button(onClick = {
            if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
            else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
        }, Modifier.padding(top = 4.dp)) { Text("Consenti notifiche") }
        StatusLine(battery, if (battery) "Nessuna restrizione di batteria" else "Ottimizzazione batteria attiva: i controlli possono essere rimandati")
        if (!battery) FilledTonalButton(onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) }
                .onFailure { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }, Modifier.padding(top = 4.dp)) { Text("Togli la restrizione") }
    }
}

/** Una o più voci, ognuna con i suoi livelli; [provaDi] aggiunge la notifica di prova. */
@Composable
private fun PassoVoci(s: NotifySettings, voci: List<Pair<Voce, String?>>, provaDi: Voce? = null, nota: String? = null) {
    val ctx = LocalContext.current
    var v by remember { mutableIntStateOf(0) }
    Panel {
        v // letto qui dentro: ogni modifica ridisegna il pannello
        voci.forEachIndexed { i, (voce, sotto) ->
            if (voci.size > 1) Text(voce.titolo, Modifier.padding(top = if (i > 0) 20.dp else 0.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            sotto?.let { Muted(it) }
            ModiVoce(s, voce, v) { l, m -> s.setModo(voce, l, m); v++ }
        }
        nota?.let { Muted(it, Modifier.padding(top = 12.dp)) }
        provaDi?.let { pv ->
            val prova = pv.livelli.firstOrNull { s.modo(pv, it) != Modo.NO }
            TextButton(onClick = { prova?.let { Notifier.test(ctx, pv, it) } }, Modifier.padding(top = 8.dp), enabled = prova != null) { Text("Prova una notifica") }
        }
    }
}

private val LIVELLI_SENSORI = listOf(
    Level.ROSSO to "Soglia rossa (critica)", Level.ARANCIONE to "Soglia arancione",
    Level.GIALLO to "Soglia gialla (attenzione)", Level.VERDE to "Rientro sotto soglia",
)

/** Quali stazioni seguire (★ le porta in cima in Home) e, una volta sola, come avvisare per tutte. */
@Composable
private fun PassoSensori(s: NotifySettings) {
    val ctx = LocalContext.current
    val stazioni = Stations.all.filter { it.monitored }
    fun sensoriDi(id: String) = Voce.sensori().filter { it.stazione == id }
    fun haAvvisi(id: String) = sensoriDi(id).any { vo -> vo.livelli.any { s.modo(vo, it) != Modo.NO } }
    var v by remember { mutableIntStateOf(0) }
    var attive by remember { mutableStateOf(stazioni.filter { haAvvisi(it.id) }.map { it.id }.toSet()) }
    var preferite by remember { mutableStateOf(s.preferite) }
    val modello = remember {
        mutableStateMapOf<Level, Modo>().apply {
            val base = stazioni.firstOrNull { it.id in attive }?.let { sensoriDi(it.id).firstOrNull() }
            LIVELLI_SENSORI.forEach { (l, _) -> put(l, base?.let { b -> s.modo(b, l) } ?: if (l == Level.VERDE) Modo.SILENZIOSA else Modo.SUONO) }
        }
    }
    fun scrivi(id: String, on: Boolean) = sensoriDi(id).forEach { vo -> vo.livelli.forEach { l -> s.setModo(vo, l, if (on) modello[l] ?: Modo.NO else Modo.NO) } }
    Panel {
        v
        Text("Stazioni da seguire", fontWeight = FontWeight.SemiBold)
        Muted("Attiva gli avvisi delle stazioni che ti interessano. La ★ le porta in cima nella Home.")
        stazioni.forEach { st ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(st.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Muted(st.subtitle)
                }
                IconButton({ preferite = (if (st.id in preferite) preferite - st.id else preferite + st.id).also { s.preferite = it } }) {
                    Icon(if (st.id in preferite) Icons.Filled.Star else Icons.Filled.StarBorder, if (st.id in preferite) "Togli dalle preferite" else "Metti tra le preferite")
                }
                Switch(st.id in attive, { on -> scrivi(st.id, on); attive = if (on) attive + st.id else attive - st.id; v++ })
            }
        }
    }
    if (attive.isNotEmpty()) Panel(Modifier.padding(top = 10.dp)) {
        v
        Text("Quando avvisarti", fontWeight = FontWeight.SemiBold)
        Muted("Vale per tutte le stazioni attive e per ogni dato (livello, pioggia, vento…). Il dettaglio per stazione si cambia in Opzioni › Notifiche.")
        LIVELLI_SENSORI.forEach { (l, titolo) ->
            SceltaModo(l, titolo, modello[l] ?: Modo.NO) { m -> modello[l] = m; attive.forEach { scrivi(it, true) }; v++ }
        }
        val prova = sensoriDi(attive.first()).firstOrNull()
        TextButton(onClick = { prova?.let { vo -> vo.livelli.firstOrNull { s.modo(vo, it) != Modo.NO }?.let { Notifier.test(ctx, vo, it) } } }, Modifier.padding(top = 8.dp)) { Text("Prova una notifica") }
    }
}

@Composable
private fun PassoAllarme(s: NotifySettings) {
    val ctx = LocalContext.current
    var v by remember { mutableIntStateOf(0) }
    fun upd(b: () -> Unit) { b(); v++ }
    val alarmOn by Alarm.active.collectAsState()
    Panel {
        v
        Muted("Dove hai scelto «Allarme», suona una sirena anche con il telefono in silenzioso, finché non la fermi (al massimo un minuto).")
        Text("Quando", Modifier.padding(top = 12.dp), fontWeight = FontWeight.Medium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            SegmentedButton(!s.allarmeSoloNotte, { upd { s.allarmeSoloNotte = false } }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Sempre") }
            SegmentedButton(s.allarmeSoloNotte, { upd { s.allarmeSoloNotte = true } }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Solo di notte") }
        }
        if (s.allarmeSoloNotte) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickTime(ctx, s.allarmeDa) { upd { s.allarmeDa = it } } }) { Text("Dalle ${hm(s.allarmeDa)}") }
                OutlinedButton(onClick = { pickTime(ctx, s.allarmeA) { upd { s.allarmeA = it } } }) { Text("Alle ${hm(s.allarmeA)}") }
            }
            Muted("Fuori da questa fascia arriva una notifica con suono.")
        }
        Text("Suono", Modifier.padding(top = 12.dp), fontWeight = FontWeight.Medium)
        SuonoAllarme.entries.forEach { suono ->
            Row(Modifier.fillMaxWidth().clickable { upd { s.allarmeSuono = suono } }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(s.allarmeSuono == suono, { upd { s.allarmeSuono = suono } })
                Column(Modifier.weight(1f)) { Text(suono.label, style = MaterialTheme.typography.bodyMedium); Muted(suono.descrizione) }
            }
        }
        CheckRow(s.allarmeVolumeMax, "Alza al massimo il volume mentre suona") { upd { s.allarmeVolumeMax = it } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (alarmOn) Button(onClick = { Alarm.stop(ctx) }) { Text("Ferma") } else TextButton(onClick = { Alarm.start(ctx, 5) }) { Text("Prova (5 secondi)") }
        }
    }
}

@Composable
private fun PassoQuiete(s: NotifySettings) {
    val ctx = LocalContext.current
    var v by remember { mutableIntStateOf(0) }
    fun upd(b: () -> Unit) { b(); v++ }
    Panel {
        v
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ore di quiete")
                Muted("In questa fascia le notifiche con suono arrivano in silenzio. L'allarme ha la sua fascia.")
            }
            Switch(s.quiete, { upd { s.quiete = it } })
        }
        if (s.quiete) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickTime(ctx, s.quieteDa) { upd { s.quieteDa = it } } }) { Text("Dalle ${hm(s.quieteDa)}") }
                OutlinedButton(onClick = { pickTime(ctx, s.quieteA) { upd { s.quieteA = it } } }) { Text("Alle ${hm(s.quieteA)}") }
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Il livello rosso suona comunque")
                    Muted("Allerta rossa e sensori oltre la soglia rossa suonano anche nelle ore di quiete.")
                }
                Switch(s.rossoSempre, { upd { s.rossoSempre = it } })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PassoRiepilogo(s: NotifySettings, pagina: Int) {
    val ctx = LocalContext.current
    pagina // si ridisegna ogni volta che si entra nella pagina
    val sensori = Voce.sensori()
    val stazioniAttive = Stations.all.filter { it.monitored && sensori.any { vo -> vo.stazione == it.id && vo.livelli.any { l -> s.modo(vo, l) != Modo.NO } } }
    Panel {
        StatusLine(Notifier.canNotify(ctx), if (Notifier.canNotify(ctx)) "Notifiche consentite" else "Notifiche bloccate")
        StatusLine(Notifier.batteryUnrestricted(ctx), if (Notifier.batteryUnrestricted(ctx)) "Nessuna restrizione di batteria" else "Batteria ottimizzata: i controlli possono ritardare")
    }
    listOf(Voce.ALLERTA, Voce.AVVISI, Voce.COMUNICAZIONI, Voce.TEMPORALI, Voce.TEMPORALI_INFO).forEach { voce ->
        Panel(Modifier.padding(top = 8.dp), padding = 12.dp) {
            Text(voce.titolo, fontWeight = FontWeight.SemiBold)
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                voce.livelli.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (l != Level.NESSUNO) { LevelDot(l, 10.dp); Hspace(3.dp) }
                        ModoPill(s.modo(voce, l))
                    }
                }
            }
        }
    }
    Panel(Modifier.padding(top = 8.dp), padding = 12.dp) {
        Text("Sensori ARPAV", fontWeight = FontWeight.SemiBold)
        Muted(if (stazioniAttive.isEmpty()) "Nessuna stazione attiva" else stazioniAttive.joinToString(", ") { it.name })
    }
    Panel(Modifier.padding(top = 8.dp), padding = 12.dp) {
        Text("Allarme e ore di quiete", fontWeight = FontWeight.SemiBold)
        Muted("Sirena «${s.allarmeSuono.label}», " + if (s.allarmeSoloNotte) "solo dalle ${hm(s.allarmeDa)} alle ${hm(s.allarmeA)}" else "a ogni ora")
        Muted(if (s.quiete) "Quiete dalle ${hm(s.quieteDa)} alle ${hm(s.quieteA)}" + if (s.rossoSempre) " (il rosso suona comunque)" else "" else "Ore di quiete spente")
    }
    Muted("Puoi cambiare tutto quando vuoi da Opzioni › Notifiche.", Modifier.padding(top = 10.dp))
}
