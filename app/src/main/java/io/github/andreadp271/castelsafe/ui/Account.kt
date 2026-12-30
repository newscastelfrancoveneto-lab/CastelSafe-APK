package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Account
import io.github.andreadp271.castelsafe.data.Utente
import kotlinx.coroutines.launch

/** Login unico (mail e password, o super admin), con "Crea account" e "Password dimenticata" che passano dal codice via mail. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AccessoAccount(onAdmin: () -> Unit) {
    val scope = rememberCoroutineScope()
    var modo by rememberSaveable { mutableStateOf("entra") } // entra, crea, dimenticata
    // salvati: per leggere il codice si passa all'app della mail e poi si torna qui. La password no: non va scritta nello stato
    var utente by rememberSaveable { mutableStateOf("") }
    var nome by rememberSaveable { mutableStateOf("") }
    var richiesta by rememberSaveable { mutableStateOf("") }
    var codice by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var vedi by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var attesa by remember { mutableStateOf(false) }
    val entra = modo == "entra"
    val colCodice = richiesta.isNotEmpty()
    val codiceMail by Account.codiceMail.collectAsState()
    LaunchedEffect(codiceMail) {
        codiceMail?.let { if (colCodice) { codice = it; errore = null } }
        Account.codiceMail.value = null
    }
    val pronto = !attesa && when {
        entra -> utente.isNotBlank() && password.isNotEmpty()
        colCodice -> codice.length == 6 && password.length >= 10
        else -> "@" in utente && (modo != "crea" || nome.isNotBlank())
    }
    fun prova(blocco: suspend () -> Unit) {
        attesa = true; errore = null
        scope.launch { runCatching { blocco() }.onFailure { errore = it.message ?: "Operazione non riuscita" }; attesa = false }
    }
    fun avanti() {
        if (pronto) prova {
            when {
                entra -> if (Account.entra(utente, password)) onAdmin()
                colCodice -> Account.impostaPassword(richiesta, codice, password, if (modo == "crea") nome.trim() else "")
                else -> richiesta = Account.chiediCodice(utente)
            }
        }
    }
    fun vai(m: String) { modo = m; richiesta = ""; codice = ""; password = ""; errore = null }
    val azioni = KeyboardActions(onGo = { avanti() })

    Panel {
        if (!entra) Text(if (modo == "crea") "Crea account" else "Password dimenticata", style = MaterialTheme.typography.titleMedium)
        if (!entra) Muted(
            if (colCodice) "Codice inviato a ${utente.trim()}. Vale 10 minuti: se non lo vedi, guarda nello spam."
            else "Ti mandiamo un codice via mail, poi scegli la ${if (modo == "crea") "" else "nuova "}password.",
            Modifier.padding(bottom = 8.dp),
        )
        if (modo == "crea" && !colCodice) OutlinedTextField(
            nome, { nome = it; errore = null }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text("Nome e cognome") }, singleLine = true,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        )
        if (!colCodice) OutlinedTextField(
            utente, { utente = it; errore = null }, Modifier.fillMaxWidth().autofill(AutofillType.Username) { utente = it }, label = { Text(if (entra) "Utente (la tua mail)" else "Mail") }, singleLine = true,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, keyboardType = KeyboardType.Email, imeAction = if (entra) ImeAction.Next else ImeAction.Go), keyboardActions = azioni,
        )
        if (colCodice) OutlinedTextField(
            codice, { codice = it.filter(Char::isDigit).take(6); errore = null }, Modifier.fillMaxWidth(), label = { Text("Codice di 6 cifre") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        )
        if (entra || colCodice) OutlinedTextField(
            password, { password = it; errore = null }, Modifier.fillMaxWidth().padding(top = 8.dp).autofill(if (entra) AutofillType.Password else AutofillType.NewPassword) { password = it },
            label = { Text(if (modo == "dimenticata") "Nuova password" else "Password") }, singleLine = true,
            visualTransformation = if (vedi) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { IconButton({ vedi = !vedi }) { Icon(if (vedi) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (vedi) "Nascondi la password" else "Mostra la password") } },
            supportingText = if (entra) null else { { Text("Almeno 10 caratteri.") } },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), keyboardActions = azioni,
        )
        errore?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
        Button({ avanti() }, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp), enabled = pronto) {
            Text(if (attesa) "Attendi…" else if (entra) "Entra" else if (!colCodice) "Inviami il codice" else if (modo == "crea") "Crea account" else "Cambia password")
        }
        if (entra) {
            OutlinedButton({ vai("crea") }, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp), enabled = !attesa) { Text("Crea account") }
            TextButton({ vai("dimenticata") }, Modifier.fillMaxWidth(), enabled = !attesa) { Text("Password dimenticata?") }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ vai("entra") }, enabled = !attesa) { Text("Torna all'accesso") }
                if (colCodice) TextButton({ prova { richiesta = Account.chiediCodice(utente); codice = "" } }, enabled = !attesa) { Text("Invia di nuovo") }
            }
            if (modo == "crea") Muted("Sul server restano la mail, il nome, la password cifrata, la data dell'ultimo accesso e le funzioni attive; se ne hai, anche cosa modifichi o invii con quelle. Restano anche le segnalazioni che invii. Puoi cancellare l'account quando vuoi.")
        }
    }
}

/** Il proprio account: nome, funzioni attive, uscita e cancellazione. */
@Composable
internal fun AccountAperto(u: Utente) {
    val scope = rememberCoroutineScope()
    var errore by remember { mutableStateOf<String?>(null) }
    var dialogo by remember { mutableStateOf("") }
    fun prova(blocco: suspend () -> Unit) { errore = null; scope.launch { runCatching { blocco() }.onFailure { errore = it.message ?: "Operazione non riuscita" } } }
    Panel {
        TestataScheda(rememberVectorPainter(Icons.Filled.Person), MaterialTheme.colorScheme.primary, u.nome.ifEmpty { u.email }, if (u.nome.isEmpty()) null else u.email) {
            TextButton({ dialogo = "esci" }) { Text("Esci") }
        }
        val funzioni = listOfNotNull("COC".takeIf { u.coc }, "Chiusure".takeIf { u.chiusure }, "Messaggi".takeIf { u.messaggi }, "Segnalazioni".takeIf { u.segnalazioni })
        Muted(if (funzioni.isNotEmpty()) "Funzioni attive: ${funzioni.joinToString()}" else "Nessuna funzione riservata: le attiva l'amministratore.", Modifier.padding(top = 8.dp))
        if (u.nome.isEmpty()) Muted("Aggiungi il tuo nome: serve all'amministratore per riconoscerti e compare nel diario del COC.", Modifier.padding(top = 4.dp))
        errore?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ dialogo = "nome" }) { Text(if (u.nome.isEmpty()) "Aggiungi il nome" else "Cambia nome") }
            TextButton({ dialogo = "cancella" }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Cancella account") }
        }
    }
    val chiudi = { dialogo = "" }
    when (dialogo) {
        "nome" -> CampoDialog("Nome e cognome", iniziale = u.nome, maiuscole = true, onOk = { n -> if (n.isNotEmpty()) prova { Account.cambiaNome(n) } }, onChiudi = chiudi)
        "esci" -> ConfermaDialog("Uscire dall'account?", "Per rientrare serviranno mail e password.", "Esci", false, { prova { Account.esci() } }, chiudi)
        "cancella" -> ConfermaDialog("Cancellare l'account?", "Mail, nome e funzioni vengono eliminati dal server. I nomi già scritti nel diario delle emergenze restano; le segnalazioni restano senza il tuo nome.", "Cancella", true, { prova { Account.cancella() } }, chiudi)
    }
}
