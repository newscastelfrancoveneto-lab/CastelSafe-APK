<div align="center">

# CastelSafe per Android

**L'app nativa per restare informati su allerte, fiumi e chiusure di Castelfranco Veneto.**

[![Ultima versione](https://img.shields.io/github/v/release/newscastelfrancoveneto-lab/CastelSafe-APK?label=ultima%20versione&style=for-the-badge&color=8d021f)](https://github.com/newscastelfrancoveneto-lab/CastelSafe-APK/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/newscastelfrancoveneto-lab/CastelSafe-APK/build.yml?branch=main&label=build&style=for-the-badge)](https://github.com/newscastelfrancoveneto-lab/CastelSafe-APK/actions/workflows/build.yml)

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?style=flat-square&logo=kotlin&logoColor=white)
![Senza servizi Google](https://img.shields.io/badge/senza-servizi%20Google-0e8a8a?style=flat-square)
![Lingua](https://img.shields.io/badge/lingua-italiano-16a34a?style=flat-square)

[**Scarica l'APK**](https://github.com/newscastelfrancoveneto-lab/CastelSafe-APK/releases/latest) · [Versione web](https://newscastelfrancoveneto-lab.github.io/CastelSafe/) · [Repo della versione web](https://github.com/newscastelfrancoveneto-lab/CastelSafe)

</div>

---

CastelSafe riunisce in un'unica app le informazioni di protezione civile per i cittadini di Castelfranco Veneto: il bollettino di allerta regionale, i livelli dei corsi d'acqua, le piogge, il radar e le strade chiuse. Questa è la versione nativa per Android della [web app](https://newscastelfrancoveneto-lab.github.io/CastelSafe/): più veloce, con widget sulla Home e notifiche che puoi regolare nel dettaglio.

<div align="center">

| Avvio | Home | Sensori | Mappa |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/00-avvio.png" width="200" alt="Schermata di caricamento"> | <img src="docs/screenshots/01-home.png" width="200" alt="Home con allerta e sensori"> | <img src="docs/screenshots/02-sensori.png" width="200" alt="Sensori ARPAV"> | <img src="docs/screenshots/03-mappa.jpg" width="200" alt="Mappa con chiusure e aree di protezione civile"> |

| Meteo | Cosa fare | Opzioni |
|:---:|:---:|:---:|
| <img src="docs/screenshots/04-meteo.png" width="200" alt="Previsioni meteo"> | <img src="docs/screenshots/05-guida.png" width="200" alt="Guida su cosa fare in caso di allerta"> | <img src="docs/screenshots/06-opzioni.png" width="200" alt="Opzioni con account, aspetto e notifiche"> |

| Segnala un problema | Il tuo account |
|:---:|:---:|
| <img src="docs/screenshots/07-segnala.png" width="200" alt="Introduzione: come segnalare un problema"> | <img src="docs/screenshots/08-account.png" width="200" alt="Introduzione: a cosa serve l'account"> |

</div>

> **In arrivo con la versione 1.1.0.** Account e segnalazioni, gli Avvisi in Home e la scheda *Opzioni* (oggi *Impostazioni*) sono già nel codice di questa repo, ma non nella 1.0.45 da scaricare. Le immagini qui sopra mostrano già la 1.1.0.

## Cosa offre

### Allerta a colpo d'occhio
La Home mostra lo stato dell'allerta regionale per la zona **E1**, oggi e domani, su sette rischi: idraulico, idrogeologico, temporali, vento, ondate di calore, neve e ghiaccio al suolo. Sotto, i sensori delle tue stazioni preferite, con la **freccia di tendenza** dell'ultima ora (sale, scende, stabile) e un avviso quando un dato sale in fretta.

### Sensori ARPAV
Livelli idrometrici, portata, pioggia (anche cumulata sulle 24 ore), vento, temperatura, umidità e radiazione solare, con grafici e soglie di attenzione. Le stazioni che segui stanno in cima alla lista.

### Mappa, radar e meteo
Mappa OpenStreetMap con strade chiuse, divieti, aree di protezione civile e corsi d'acqua: toccandone uno e scegliendo *Percorso dell'acqua* vedi da dove viene (monte) e dove va (valle). Radar delle precipitazioni e previsioni del tempo. Il pulsante *Naviga* apre l'app di navigazione che preferisci.

### Segnala un problema
Strade allagate, alberi caduti, buche, ostacoli o frane: scegli il punto sulla mappa e, se vuoi, aggiungi descrizione, foto e telefono. Chi gestisce le segnalazioni le controlla e può scriverti in chat; solo quelle confermate vanno sulla mappa, senza il tuo nome. **Non serve a chiedere soccorso: se qualcuno è in pericolo chiama il 112.**

### Un solo account
Allerte, sensori e mappa si usano senza account. Serve per inviare segnalazioni: si crea con mail e password da *Opzioni* e vale anche sul sito. A chi è autorizzato l'amministratore attiva le funzioni riservate (COC, chiusure, messaggi, segnalazioni), che compaiono come schede nella barra in basso.

### Notifiche che decidi tu
Per ogni tipo di notifica (allerta, sensori, avvisi, temporali, comunicazioni) e per ogni livello scegli come essere avvisato:

| Modo | Cosa succede |
|---|---|
| **Nessuna** | Non ricevi nulla |
| **Silenziosa** | Compare solo nella tendina |
| **Con suono** | Suono e vibrazione |
| **Allarme** | Sirena anche con il telefono in silenzioso, fino a quando la fermi |

Puoi impostare le **ore di quiete** e far suonare l'allarme solo di notte. L'app ti avvisa anche se i dati dei sensori smettono di aggiornarsi o se il server non risponde.

### Gestione emergenze (COC e squadre)
Area riservata: il COC entra con il proprio account, le squadre con il QR o il codice. Il COC **apre l'emergenza** dandole un nome, registra le segnalazioni dei cittadini, gestisce postazioni e squadre (stati, turni, presenze, richieste, percorsi sulla mappa) e segue tutto nel diario. A fine evento la **chiude**: squadre archiviate, postazioni eliminate e, dal menu iniziale, le **emergenze del passato** con il loro log. Le squadre vedono solo le proprie indicazioni, segnalano arrivo e rientro e possono condividere la posizione GPS.

### Widget
Allerta, sensori, grafico di un sensore e radar direttamente sulla Home del telefono, con le letture che scegli tu.

### Cosa fare in caso di allerta
Una guida pratica per ogni rischio (alluvione, temporali, vento forte, neve e ghiaccio, caldo, terremoto, rischio industriale) con le azioni da fare prima, durante e dopo e il kit di emergenza. Al primo avvio, una breve introduzione spiega le funzioni principali; puoi rivederla da *Opzioni*.

### Su misura
Tema chiaro, scuro o dai colori dello sfondo, scheda di avvio a scelta, schermo sempre acceso durante la consultazione di un grafico e controllo automatico degli aggiornamenti.

## Installazione

1. Dal telefono apri la pagina delle **[release](https://github.com/newscastelfrancoveneto-lab/CastelSafe-APK/releases/latest)** e scarica il file `CastelSafe-X.Y.Z.apk`.
2. Aprilo. Android ti chiederà di consentire l'installazione da questa origine: è normale, l'app non è pubblicata sul Play Store.
3. Al primo avvio, consenti le **notifiche** (Android 13 e successivi).

**Requisiti:** Android 8.0 o successivo.

**Aggiornamenti.** L'app controlla da sola le nuove versioni su questa pagina e te le propone.

> **Notifiche che arrivano in ritardo?** Alcuni produttori (Oppo, Xiaomi, Huawei e altri) chiudono le app in background per risparmiare batteria. Per ricevere le allerte in tempo, escludi CastelSafe dall'ottimizzazione della batteria nelle impostazioni del telefono.

## Privacy

- Nessun servizio Google né tracciamento pubblicitario.
- L'app si usa senza account. Chi ne crea uno lascia sul server mail, nome, password cifrata, data dell'ultimo accesso e funzioni attive (per chi ne ha, anche cosa modifica o invia con quelle), e può cancellarli da *Opzioni › Account*.
- Le segnalazioni che invii restano sul server con il tuo account: nome, mail, telefono e foto (se li aggiungi) e i messaggi della chat li vede solo chi le gestisce, sulla mappa compaiono tipo, punto, indirizzo e descrizione. La foto viene ridotta e ripulita dai dati nascosti (posizione, telefono) prima dell'invio, e si cancella 90 giorni dopo l'ultima modifica della segnalazione, come telefono e chat. Se la segnalazione passa al COC, nome e telefono restano anche nel registro dell'emergenza. Per scrivere l'indirizzo, l'app chiede a OpenStreetMap quale via c'è nel punto scelto.
- Le impostazioni e i filtri delle notifiche restano **sul tuo telefono**.
- Le statistiche d'uso sono anonime (un identificativo casuale, nessun dato personale) e si disattivano da *Opzioni*.
- La posizione è facoltativa: viene chiesta solo se tocchi *La mia posizione* sulla mappa e serve solo a mostrarti sulla mappa, sul telefono.

## Da dove arrivano i dati

| Dato | Fonte |
|---|---|
| Bollettino di allerta | Regione del Veneto, Protezione Civile |
| Livelli, portate, piogge, vento, temperatura | ARPAV (licenza [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.it)) |
| Previsioni meteo | ARPAV |
| Radar delle precipitazioni | Dipartimento della Protezione Civile |
| Cartografia | © contributori di [OpenStreetMap](https://www.openstreetmap.org/copyright) |
| Chiusure e avvisi | Inseriti dagli operatori autorizzati, più le segnalazioni dei cittadini confermate |

> I dati ARPAV sono pubblicati senza validazione preventiva e possono essere corretti in un secondo momento.

## Per chi sviluppa

**Stack.** Kotlin e Jetpack Compose (Material 3), Navigation Compose, OkHttp, kotlinx.serialization, WorkManager per i controlli in background, Glance per i widget, osmdroid per la mappa. Nessuna dipendenza da Google Play Services.

**Struttura.**

```
app/src/main/java/io/github/andreadp271/castelsafe/
├── data/     modelli, accesso ai dati, account, notifiche, tendenze, aggiornamenti
├── ui/       schermate (Home, Sensori, Mappa, Opzioni, account, segnalazioni, emergenze)
└── widget/   widget della Home
```

**Compilare.** Servono JDK 17 e l'Android SDK.

```bash
./gradlew assembleDebug      # APK di prova in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest  # prove automatiche
```

Le versioni firmate di rilascio si producono con una chiave riservata che non fa parte della repo: dalla copia locale si compila solo la versione di prova, che si chiama *CastelSafe Pre* e si installa accanto a quella ufficiale. Per i dati e le notifiche in tempo reale serve il servizio CastelSafe, che non fa parte di questa repo.

**Pubblicare una versione.**

1. Aumenta `versionCode` e `versionName` in `app/build.gradle.kts` e scrivi le note in `fastlane/metadata/android/it-IT/changelogs/<versionCode>.txt`.
2. Esegui `git tag vX.Y.Z && git push --tags`: un workflow compila e firma l'APK e lo pubblica come release `CastelSafe-X.Y.Z.apk`.

La chiave di firma non deve mai cambiare: con una chiave diversa gli aggiornamenti non si installano sopra la versione esistente.

## Avvertenza

CastelSafe è uno strumento informativo e **non sostituisce i canali ufficiali** né il giudizio sul posto. In caso di pericolo immediato chiama il **112**.

## Segnalazioni

Un errore o un'idea? Apri una [segnalazione](https://github.com/newscastelfrancoveneto-lab/CastelSafe-APK/issues). Per un problema di sicurezza non usare le issue pubbliche: contatta direttamente i gestori del progetto.

---

<div align="center">
<sub>Progetto civico per Castelfranco Veneto · Dati ARPAV Veneto (CC BY 4.0) · © contributori di OpenStreetMap</sub>
</div>
