package io.github.andreadp271.castelsafe.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.andreadp271.castelsafe.data.Account
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.Notifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.IOException

/** Ultimo messaggio e quanti sono nuovi, nella scheda della segnalazione. */
@Composable
internal fun AnteprimaChat(c: JsonObject?) {
    if (c == null) return
    val nuovi = c.n("nuovi") ?: 0
    if (nuovi > 0) Text(if (nuovi == 1L) "1 messaggio nuovo" else "$nuovi messaggi nuovi", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    Muted("Chat: «${c.s("testo").ifEmpty { "foto" }}»", Modifier.padding(top = if (nuovi > 0) 0.dp else 8.dp))
}

/** Chat su una segnalazione, tra chi l'ha inviata ([lato] "mia") e chi la controlla ("gestione" dal proprio account, "admin" dal super admin). */
@Composable
fun ChatScreen(nav: Nav, lato: String, id: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val mia = lato == "mia"
    val g = if (lato == "admin") Admin.gestione else Account.gestione
    val nomeFoto = "chat-$id.jpg"
    var chat by remember { mutableStateOf<JsonObject?>(null) }
    var testo by rememberSaveable { mutableStateOf("") }
    var foto by rememberSaveable { mutableIntStateOf(0) }
    var allega by rememberSaveable { mutableStateOf(false) }
    var preparo by remember { mutableStateOf(false) }
    var attesa by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var rete by remember { mutableStateOf<String?>(null) } // errore dell'ultima lettura: sparisce da solo alla prossima riuscita
    var grande by remember { mutableStateOf<ImageBitmap?>(null) }
    suspend fun carica() {
        try { chat = if (mia) Account.chat(id) else g.chat(id); rete = null; Notifier.chatLetta(ctx, if (mia) "mia" else "gestione", id) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { rete = e.message ?: "Chat non aggiornata" }
    }
    val lc = LocalLifecycleOwner.current
    LaunchedEffect(lc) { lc.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { carica(); delay(5000) } } }

    Column(Modifier.fillMaxSize().imePadding()) {
        val c = chat
        Bar(c?.let { tipoStrada(it.s("tipo")).first } ?: "Chat", c?.let { x -> listOf(x.s("nome"), x.s("indirizzo")).filter { it.isNotEmpty() }.joinToString(" · ") }, onBack = nav::back)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true, contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
            items(c?.list("messaggi").orEmpty().asReversed(), key = { it.s("id") }) { m ->
                val mio = m.s("mio") == "true"
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mio) Alignment.End else Alignment.Start) {
                    Surface(
                        Modifier.widthIn(max = 300.dp), shape = RoundedCornerShape(16.dp),
                        color = if (mio) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            if (m.s("testo").isNotEmpty()) Text(m.s("testo"))
                            if (m.s("foto") == "true") {
                                if (mia) Text("Foto inviata") else TextButton({
                                    scope.launch {
                                        try {
                                            val b = g.foto(id)
                                            grande = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() } ?: throw IOException("La foto non si apre")
                                        } catch (e: IOException) { errore = e.message }
                                    }
                                }) { Text("Vedi foto") }
                            }
                        }
                    }
                    Muted((if (mio) "" else if (mia) "CastelSafe · " else "") + dataOra(m.d("creato")?.toLong()) + if (mio && m.s("letto") == "true") " · letto" else "", Modifier.padding(horizontal = 6.dp))
                }
            }
            item {
                Muted(if (mia) "Chi controlla le segnalazioni non risponde sempre subito. Se qualcuno è in pericolo chiama il 112."
                    else "Chi ha segnalato riceve una notifica nell'app e, se non legge, una mail. Il tuo nome non compare.", Modifier.padding(bottom = 8.dp))
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            (errore ?: rete)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (c != null && c.s("aperta") != "true") Muted("In questa chat non si può più scrivere.")
            if (c != null && c.s("aperta") == "true") {
                val conFoto = mia && c.s("foto") != "true"
                if (conFoto && allega) Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    AllegaFoto(nomeFoto, foto, preparo, { preparo = it }, { errore = it }) { foto = it; errore = null }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (conFoto) IconButton({ allega = !allega }, enabled = foto == 0 || !allega) { Icon(Icons.Default.AddAPhoto, "Aggiungi una foto") }
                    OutlinedTextField(testo, { testo = it.take(500); errore = null }, Modifier.weight(1f), placeholder = { Text("Scrivi un messaggio") }, maxLines = 4,
                        shape = RoundedCornerShape(24.dp), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
                    IconButton({
                        attesa = true; errore = null
                        scope.launch {
                            runCatching {
                                if (mia) Account.scrivi(id, testo.trim(), if (conFoto) leggiFoto(ctx, nomeFoto, foto) else null) else g.scrivi(id, testo.trim())
                            }.onSuccess { testo = ""; foto = 0; allega = false; fileFoto(ctx, nomeFoto).delete(); carica() }.onFailure { errore = it.message ?: "Invio non riuscito" }
                            attesa = false
                        }
                    }, enabled = !attesa && !preparo && (testo.isNotBlank() || conFoto && foto > 0)) { Icon(Icons.AutoMirrored.Filled.Send, "Invia") }
                }
            }
        }
    }
    grande?.let { FotoGrande(it) { grande = null } }
}
