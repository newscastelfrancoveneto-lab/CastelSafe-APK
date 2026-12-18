package io.github.andreadp271.castelsafe.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.andreadp271.castelsafe.R
import io.github.andreadp271.castelsafe.data.Chiusura
import io.github.andreadp271.castelsafe.data.Repo

/** Azioni di navigazione usate dalle schermate. */
class Nav(val c: NavHostController) {
    fun back() { if (!c.popBackStack()) tab("home") }
    fun go(route: String) { c.navigate(route) { launchSingleTop = true } }

    /**
     * Cambio di scheda: ogni scheda conserva la propria pila, tranne quella iniziale che torna
     * sempre alla sua radice (altrimenti ripristinerebbe ad esempio il meteo aperto prima).
     */
    fun tab(route: String) {
        val startRoute = c.graph.findStartDestination().route
        if (route == startRoute) {
            c.popBackStack(c.graph.findStartDestination().id, inclusive = false)
            return
        }
        c.navigate(route) {
            popUpTo(c.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    /** Apre la mappa centrata su un punto. */
    fun showOnMap(lat: Double, lon: Double) {
        MapFocus.target.value = MapFocus.Target(lat, lon)
        tab("mappa")
    }
}

private data class Tab(val route: String, val label: String, val icon: @Composable () -> Painter)

private val tabs = listOf(
    Tab("home", "Home") { rememberVectorPainter(Icons.Filled.Home) },
    Tab("sensori", "Sensori") { painterResource(R.drawable.ic_tab_sensori) },
    Tab("mappa", "Mappa") { painterResource(R.drawable.ic_tab_mappa) },
    Tab("avvisi", "Avvisi") { rememberVectorPainter(Icons.Filled.Warning) },
    Tab("altro", "Impostazioni") { rememberVectorPainter(Icons.Filled.Settings) },
)

private val topLevel = setOf("home", "sensori", "mappa", "avvisi", "altro")

/** Scheda "naturale" di una schermata aperta da una notifica. */
private fun tabOf(route: String): String = when {
    route.startsWith("stazione") -> "sensori"
    route in setOf("notifiche", "info", "aggiornamenti", "diagnostica", "emergenze", "accesso", "admin") -> "altro"
    route in topLevel -> route
    else -> "home"
}

@Composable
fun App(pendingRoute: String?, onRouteHandled: () -> Unit) {
    val controller = rememberNavController()
    val nav = Nav(controller)
    val entry by controller.currentBackStackEntryAsState()
    // la scheda evidenziata resta quella da cui si è partiti (es. il meteo aperto dalla mappa)
    val start = remember { io.github.andreadp271.castelsafe.data.AppSettings.startTab.takeIf { it in topLevel } ?: "home" }
    var current by rememberSaveable { mutableStateOf(start) }
    LaunchedEffect(entry) { entry?.destination?.route?.takeIf { it in topLevel }?.let { current = it } }
    val chiusure by Repo.chiusure.collectAsState()
    val attivi = chiusure.data.orEmpty().count { it.stato() == Chiusura.Stato.IN_CORSO }

    LaunchedEffect(pendingRoute) {
        val r = pendingRoute ?: return@LaunchedEffect
        current = tabOf(r)
        when {
            r.startsWith("stazione/") -> { nav.tab("sensori"); nav.go(r) }
            r in topLevel -> nav.tab(r)
            else -> { nav.tab(tabOf(r)); nav.go(r) }
        }
        onRouteHandled()
    }

    var welcome by remember { mutableStateOf(!io.github.andreadp271.castelsafe.data.AppSettings.welcomeSeen) }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (entry?.destination?.route != "emergenze") NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route,
                        onClick = {
                            // di nuovo sulla scheda attiva: torna alla sua schermata principale
                            if (current == t.route && t.route != start) controller.popBackStack(t.route, false) else nav.tab(t.route)
                            current = t.route
                        },
                        icon = {
                            if (t.route == "avvisi" && attivi > 0) BadgedBox(badge = { Badge { Text("$attivi") } }) { Icon(t.icon(), null) }
                            else Icon(t.icon(), null)
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { inner ->
        NavHost(
            controller, startDestination = start, modifier = Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner),
            // dissolvenza breve: quella predefinita (700 ms) rende lenti i cambi di schermata
            enterTransition = { fadeIn(tween(150)) }, exitTransition = { fadeOut(tween(100)) },
            popEnterTransition = { fadeIn(tween(150)) }, popExitTransition = { fadeOut(tween(100)) },
        ) {
            composable("home") { HomeScreen(nav) }
            composable("allerta") { AllertaScreen(nav) }
            composable("guida") { GuidaScreen(nav) }
            composable("sensori") { SensoriScreen(nav) }
            // "dato" (facoltativo): la scheda da aprire, es. il dato che il carosello della Home mostrava
            composable(
                "stazione/{id}?dato={dato}",
                arguments = listOf(navArgument("dato") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { StazioneScreen(nav, it.arguments?.getString("id").orEmpty(), it.arguments?.getString("dato")) }
            composable("mappa") { MapScreen(nav) }
            composable("avvisi") { AvvisiScreen(nav) }
            composable("altro") { SettingsScreen(nav) }
            composable("meteo") { MeteoScreen(nav) }
            composable("contatti") { ContattiScreen(nav) }
            composable("notifiche") { NotificheScreen(nav) }
            composable("info") { InfoScreen(nav) }
            composable("aggiornamenti") { UpdateScreen(nav) }
            composable("diagnostica") { DiagnosticsScreen(nav) }
            composable("emergenze") { EmergenzeScreen(nav) }
            composable("accesso") { AccessoScreen(nav) }
            composable("admin") { AdminScreen(nav) }
            composable("benvenuto") { Benvenuto { nav.back() } }
        }
    }
    // primo avvio: l'introduzione copre l'app finché non si chiude
    if (welcome) Benvenuto { io.github.andreadp271.castelsafe.data.AppSettings.welcomeSeen = true; welcome = false }
    // all'apertura: schermata rossa con i passaggi di caricamento, poi dissolvenza sull'app
    var avvio by remember { mutableStateOf(!AvvioStato.mostrato) }
    androidx.compose.animation.AnimatedVisibility(avvio, exit = fadeOut(tween(350))) {
        Avvio { AvvioStato.mostrato = true; avvio = false }
    }
    }
}
