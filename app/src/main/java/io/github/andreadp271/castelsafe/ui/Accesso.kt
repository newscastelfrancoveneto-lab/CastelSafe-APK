package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.launch

/** Pagina di accesso per chi lavora: squadra, COC e amministrazione, con le sessioni già aperte in cima. */
@Composable
fun AccessoScreen(nav: Nav) {
    val scope = rememberCoroutineScope()
    var coc by remember { mutableStateOf(AppSettings.emergenzeToken.isNotEmpty()) }
    var admin by remember { mutableStateOf(AppSettings.adminToken.isNotEmpty()) }
    Column(Modifier.fillMaxSize()) {
        Bar("Accesso", "COC, squadre e amministrazione", onBack = nav::back)
        if (coc || admin) Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp)) {
            Panel(padding = 12.dp) {
                Text("Sei già dentro", fontWeight = FontWeight.SemiBold)
                if (coc) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Gestione emergenze", Modifier.weight(1f))
                    TextButton({ nav.go("emergenze") }) { Text("Apri") }
                    TextButton({ scope.launch { Emergenze.logout(); coc = false } }) { Text("Esci") }
                }
                if (admin) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Amministrazione", Modifier.weight(1f))
                    TextButton({ nav.go("admin") }) { Text("Apri") }
                    TextButton({ scope.launch { Admin.logout(); admin = false } }) { Text("Esci") }
                }
            }
        }
        EmergenzeLogin(onEntrato = { nav.go("emergenze") }, onAdmin = { nav.go("admin") })
    }
}
