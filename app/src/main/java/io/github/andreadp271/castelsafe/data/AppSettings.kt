package io.github.andreadp271.castelsafe.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Preferenze generali dell'app (aspetto, avvio, privacy, aggiornamenti), come in Capotreno. */
object AppSettings {
    enum class Theme(val label: String) { SYSTEM("Sistema"), LIGHT("Chiaro"), DARK("Scuro") }
    enum class Palette(val label: String) { CASTELSAFE("CastelSafe"), DYNAMIC("Dallo sfondo") }

    val startTabs = listOf("home" to "Home", "sensori" to "Sensori", "mappa" to "Mappa")

    private lateinit var prefs: SharedPreferences
    private val _theme = MutableStateFlow(Theme.SYSTEM)
    val theme: StateFlow<Theme> = _theme
    private val _palette = MutableStateFlow(Palette.CASTELSAFE)
    val palette: StateFlow<Palette> = _palette
    private val _portrait = MutableStateFlow(true)
    val portrait: StateFlow<Boolean> = _portrait

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        _theme.value = enumOr(prefs.getString("theme", null), Theme.SYSTEM)
        _palette.value = enumOr(prefs.getString("palette", null), Palette.CASTELSAFE)
        _portrait.value = prefs.getBoolean("portrait", true)
        _adminToken.value = prefs.getString("admin_token", "")!!
        // versioni precedenti: un posto solo per squadra e COC. Si tiene come squadra; se era del COC lo scopre la schermata
        prefs.getString("emergenze_token", "")!!.takeIf { it.isNotEmpty() }?.let { prefs.edit().putString("squadra_token", it).remove("emergenze_token").apply() }
        _squadraToken.value = prefs.getString("squadra_token", "")!!
        _utente.value = Utente.da(prefs.getString("utente", null))
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E) =
        runCatching { enumValueOf<E>(name!!) }.getOrDefault(default)

    fun setTheme(t: Theme) { _theme.value = t; prefs.edit().putString("theme", t.name).apply() }
    fun setPalette(p: Palette) { _palette.value = p; prefs.edit().putString("palette", p.name).apply() }
    fun setPortrait(v: Boolean) { _portrait.value = v; prefs.edit().putBoolean("portrait", v).apply() }

    /** Scheda aperta all'avvio. */
    var startTab: String
        get() = prefs.getString("start_tab", "home")!!
        set(v) = prefs.edit().putString("start_tab", v).apply()

    /** Schermo sempre acceso mentre si guarda il grafico di un sensore (es. durante una piena). */
    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", false)
        set(v) = prefs.edit().putBoolean("keep_screen_on", v).apply()

    /** Radar precipitazioni già acceso quando si apre la mappa. */
    var radarAtStart: Boolean
        get() = prefs.getBoolean("radar_at_start", false)
        set(v) = prefs.edit().putBoolean("radar_at_start", v).apply()

    /** Sfondo della mappa ("stradale", "satellite" o "mista"), ricordato tra un avvio e l'altro. */
    var mapBase: String
        get() = prefs.getString("map_base", null) ?: if (prefs.getBoolean("map_sat", false)) "satellite" else "stradale"
        set(v) = prefs.edit().putString("map_base", v).apply()

    /** Livelli della mappa spenti dall'utente (nomi di Layer), ricordati tra un avvio e l'altro. Il radar non c'è: riparte sempre spento. */
    var layersOff: Set<String>
        get() = prefs.getStringSet("layers_off", emptySet()).orEmpty()
        set(v) = prefs.edit().putStringSet("layers_off", v).apply()

    /** Categorie OSM nascoste nell'editor delle chiusure (come la pagina admin: le strade in costruzione partono nascoste). */
    var osmNascoste: Set<String>
        get() = prefs.getStringSet("osm_nascoste", setOf("cantiere")).orEmpty()
        set(v) = prefs.edit().putStringSet("osm_nascoste", v).apply()

    /** Sfondo della mappa del gestionale emergenze (a parte, come nel web). */
    var emBase: String
        get() = prefs.getString("em_base", null) ?: if (prefs.getBoolean("em_sat", false)) "satellite" else "stradale"
        set(v) = prefs.edit().putString("em_base", v).apply()

    /** Statistiche anonime d'uso (stesso sistema della PWA). */
    var analytics: Boolean
        get() = prefs.getBoolean("analytics", true)
        set(v) = prefs.edit().putBoolean("analytics", v).apply()

    /** Introduzione vista (o saltata): non si ripropone da sola. */
    var welcomeSeen: Boolean
        get() = prefs.getBoolean("welcome_seen", false)
        set(v) = prefs.edit().putBoolean("welcome_seen", v).apply()

    /** Pagine su segnalazioni e account già viste: sono arrivate dopo, a chi conosce già l'app si mostrano una volta sola. */
    var novitaAccountViste: Boolean
        get() = prefs.getBoolean("novita_account", false)
        set(v) = prefs.edit().putBoolean("novita_account", v).apply()

    /** Controllo degli aggiornamenti su GitHub all'avvio (al massimo una volta al giorno). */
    var autoUpdateCheck: Boolean
        get() = prefs.getBoolean("auto_update_check", true)
        set(v) = prefs.edit().putBoolean("auto_update_check", v).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong("last_update_check", 0L)
        set(v) = prefs.edit().putLong("last_update_check", v).apply()

    /** Colori delle emergenze (gravità) pensati per chi ha problemi coi colori, con la lettera sul segnaposto. */
    var daltonici: Boolean
        get() = prefs.getBoolean("colori_daltonici", false)
        set(v) = prefs.edit().putBoolean("colori_daltonici", v).apply()

    /** Sessione dell'area amministrazione del server (vuoto = non entrato). */
    private val _adminToken = MutableStateFlow("")
    val adminTokenFlow: StateFlow<String> = _adminToken
    var adminToken: String
        get() = _adminToken.value
        set(v) { prefs.edit().putString("admin_token", v).apply(); _adminToken.value = v }

    /** Sessione della squadra aperta con QR o codice (vuoto = non entrato). */
    private val _squadraToken = MutableStateFlow("")
    val squadraTokenFlow: StateFlow<String> = _squadraToken
    var squadraToken: String
        get() = _squadraToken.value
        set(v) { prefs.edit().putString("squadra_token", v).apply(); _squadraToken.value = v }

    /** Account personale (null = non entrato). */
    private val _utente = MutableStateFlow<Utente?>(null)
    val utenteFlow: StateFlow<Utente?> = _utente
    var utente: Utente?
        get() = _utente.value
        set(v) { prefs.edit().putString("utente", v?.json()).apply(); _utente.value = v }
}
