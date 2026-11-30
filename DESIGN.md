# Panik Attak. Quadrante notturno

Audit e direzione visiva per Android, 30 novembre 2026

**Oggi deve rispondere a «Quando suona?». La sveglia deve rispondere a «Cosa devo fare adesso?».** Sono due letture diverse. Oggi guida con l’ora, la sveglia in corso guida con la prova. Tutto il resto si organizza attorno a queste due informazioni.

## Audit dell’interfaccia attuale

Panik Attak serve chi configura un risveglio la sera e deve interagire con una sveglia appena sveglio, anche a telefono bloccato. Il verde lime, le cifre tabulari e la distinzione fra singolo richiamo e intera mattina sono già riconoscibili. L’eccesso di superfici arrotondate e pulsanti pieni fa sembrare ugualmente importanti un filtro, una preferenza e un’azione che interrompe un allarme. Il difetto più grave è una promessa falsa nella fotocamera, proprio quando l’utente ha meno tempo per capire cosa fare.

**Base di verifica.** Sorgenti Android `70635a5` della [PR #3][wake-pr], così l’audit comprende anche il blocco della matematica, la suoneria notturna, l’adattamento e il backup. Il riscontro visivo dell’interfaccia attuale viene dalla schermata di Abitudini già pubblicata, con dati simulati. La build candidata è stata compilata, ma i timeout d’avvio nell’emulatore hanno impedito nuove catture ripetibili. Il confronto a 320 dp e font 200% resta una prova di rilascio. L’audit applica a schermate native le regole Hallmark sul contenimento (4), sulla correttezza dei dati (46a), sulle sovraetichette ornamentali (54), sulla punteggiatura da template (63) e sulle microetichette (67). I riscontri visivi e di codice sono distinti dalle prove di accessibilità da eseguire. [Hallmark][hallmark] · [Schermata storica][habits-old]

| Priorità | Riscontro | Intervento minimo |
| --- | --- | --- |
| **Blocco** | La fotocamera invita a scegliere Matematica difficile anche mentre la sveglia la blocca fino alla fine programmata. Il testo della fotocamera e lo stato della sfida si contraddicono. [Fotocamera, riga 79][lens] · [Sfida, righe 67–75][camera-gate] | Correzione di testo e stato. Mostrare la stessa disponibilità nelle due schermate, compreso l’orario di sblocco. |
| **Blocco** | Oggi mette il richiamo in primo piano e accoda il riquadro dei permessi dopo le altre routine. Il riquadro usa un invito generico. Il volume della sveglia a zero viene controllato durante l’attivazione, in un altro flusso. [Oggi, righe 69–90][today] · [Attivazione][ready] | Ricomporre il primo schermo. Rendere visibile accanto all’ora il requisito mancante e il percorso per risolverlo. |
| **Blocco** | Nelle prove di memoria le celle mostrano cerchi differenziati dal colore. I pulsanti di risposta hanno un nome per il lettore di schermo, mentre la striscia del campione usa il solo glifo. Nella prova dell’intruso i nomi accessibili identificano la posizione, ma omettono forma e orientamento. [Prove, righe 53–63][puzzle] | Dare alla stessa prova una rappresentazione equivalente con simboli o nomi, nell’ordine di presentazione. Verificare con TalkBack e senza percezione del colore. |
| **Forte** | La sveglia apre con marchio, nome della routine, fase, ora da 58 sp e istruzione generica. Nel frattempo il compito concreto scende. La fotocamera usa la stessa ricetta visiva per il pulsante utile e per l’alternativa bloccata. [Sveglia, righe 30–39][alarm] · [Sfida, righe 25–44][camera-start] | Ricomporre. Il verbo della prova diventa il titolo. Lo sblocco futuro diventa testo informativo. |
| **Forte** | Durante una sequenza, Oggi impila schede con azioni prima della prossima ora. Il widget, nel fine settimana libero, mostra il saluto prima del prossimo evento e lascia vuoto il dettaglio. [Oggi, righe 40–59][today-running] · [Widget, righe 54–75][widget] | Dare precedenza allo stato operativo. Mostrare il saluto solo dove l’ora e lo stato della sveglia restano leggibili. |
| **Forte** | La composizione del dettaglio mette «Gestisci» prima dello stato. Lo stesso orario è vicino a «Modifica» tanto quando rappresenta il primo orario configurato quanto quando rappresenta il prossimo richiamo reale. Il carosello mostra una fase alla volta. [Dettaglio, righe 224–250][routine-detail] · [Carosello][carousel] | Distinguere l’orario programmato dall’evento imminente e far leggere l’intera sequenza in una lista temporale. |
| **Forte** | La libreria grafica parte da raggio 28 dp per le schede, 20 dp per i pulsanti e una fascia lime per i contenuti centrali. In Abitudini filtri, metriche e selezione di navigazione competono per lo stesso accento. [Componenti, righe 11–22][ui] · [Statistiche][habits] | Definire ruoli per accento, superficie, separatore e azione. Tagliare i contenitori che non raggruppano contenuti utili. |
| **Forte** | In Impostazioni suono, notifiche, affidabilità, storico, adattamento, backup e prove assumono lo stesso peso. «Completa la configurazione» rimanda l’utente a una pagina in cui deve ancora cercare il problema. [Impostazioni, righe 63–102][settings] | Mettere in cima le condizioni che possono impedire il risveglio, ognuna con esito e azione diretta. Tenere le preferenze sotto. |
| **Forte** | Il grafico di Abitudini usa assi da 10 dp convertiti in funzione della scala caratteri, punti disegnati su canvas e selezione al tocco. Esiste già «Mostra i dati». Va mantenuto come accesso equivalente e portato accanto al grafico. [Grafico, righe 31–52][chart] · [Tabella][habits] | Rendere accessibile la lettura completa con la tabella e differenziare le due serie per forma e testo. Provare assi e legenda a caratteri grandi. |
| **Finitura** | «A modo tuo», «Dal sonno al panico», spaziatura larga delle microetichette e slogan finale occupano lo spazio in cui leggere posate, orari, stati e azioni. [Dettaglio, righe 226–262][routine-detail] | Eliminare slogan e microetichette decorative. Lasciare il tono a titoli brevi e alla tipografia. |

Il contrasto di base è un punto di forza verificato sui colori sorgente. Il testo principale rispetto al fondo arriva a **17,31∶1**, il testo attenuato sulla scheda a **6,57∶1** e l’inchiostro sul lime a **13,82∶1**. La critica riguarda la gerarchia, la semantica dei controlli e la composizione. Le trasparenze, gli stati disabilitati e il testo sopra a immagini richiedono una misura sui pixel del rendering. [Colori sorgente][ui] · [Indicazioni Android][android-access]

## La nuova immagine

![Proposta per Oggi e Sveglia in corso, con l’orario in primo piano a sinistra e la prova fotografica in primo piano a destra](docs/images/panik-attak-quadrante.svg)

*Due schermate di progetto con orari d’esempio. Le misure native definitive sono definite qui sotto.*

**Quadrante notturno** riprende la leggibilità di una sveglia da comodino. Il fondo è opaco. L’ora è il numero più grande e una linea sottile allinea le fasi nel dettaglio della sequenza. Il nome **Panik Attak** e il fulmine restano riconoscibili nel launcher e dove serve identificare l’app. Nei percorsi operativi il titolo identifica prima la destinazione o il compito.

- **Firma.** Ora, stato e prossimo passo nello stesso campo visivo. Su Oggi l’ora assoluta ha la precedenza sul conto alla rovescia. Nella prova attiva il compito ha la precedenza sull’ora del richiamo.
- **Densità.** Una superficie per gruppo di contenuti. Routine e intervalli sono righe con divisori. La scheda diventa utile per uno stato che richiede una decisione o per un gruppo realmente contenuto.
- **Accento.** Il lime evidenzia l’azione primaria o il valore dominante. La selezione di navigazione può avere una linea lime con una voce esplicita. Avviso ed errore hanno testo e segno propri.
- **Tono.** Verbi ed effetti concreti. Sulla sveglia «Spegni solo questa» e «Ferma la mattina» restano distinguibili a colpo d’occhio. Le prove possono essere impegnative. Leggere e usare l’interfaccia deve essere immediato.

### Colore e tipo

| Ruolo | Valore | Uso |
| --- | --- | --- |
| Fondo | `#101510` | Quadrante, pagine e schermo sveglia |
| Superficie | `#1A2118` | Pannelli di controllo, campi e selezioni raggruppate |
| Testo | `#F3F6ED` | Orari, titoli, azioni secondarie |
| Testo secondario | `#AFBBA7` | Metadati e istruzioni di supporto |
| Accento storico | `#DCFA84` | Valore dominante, selezione e azione primaria |
| Testo su accento | `#18200C` | Etichette dei controlli pieni |
| Bordo attivo | `#788572` | Contorno dei controlli secondari |
| Divisore | `#394437` | Separazione decorativa fra righe |
| Focus | `#E7FFA9` | Anello esterno da 2 dp, con stacco di 2 dp |
| Avviso | `#FFD17E` | Requisito mancante o attenzione operativa |
| Errore | `#FF9084` | Risposta errata, operazione fallita o errore di campo |

Sul fondo proposto il testo principale arriva a **16,90∶1**. Il secondario sulla superficie arriva a **8,23∶1**, l’etichetta sul lime a **14,43∶1** e il bordo attivo sulla superficie a **4,23∶1**. Ogni stato implementato va riverificato con i suoi colori effettivi.

- **Font.** Roboto di sistema per la lettura, `sans-serif-condensed` con cifre tabulari per il quadrante e gli orari. Ora in Oggi 72 sp di partenza, titoli 28 sp, compito della sveglia 28–34 sp, testo operativo 16 sp, testo secondario 14 sp, metadati 12 sp. Ridistribuire lo spazio con la scala caratteri Android. Misurare l’ora nel contenitore e mantenere ore e minuti leggibili come un’unica unità.
- **Spazio.** Scala 4, 8, 12, 16, 24, 32, 48 dp. Margine laterale 24 dp, 16 dp sui telefoni compatti. Raggio controlli 8 dp e pannelli 12 dp. Pulsante primario di almeno 56 dp in altezza, controlli e righe interattive di almeno 48 × 48 dp effettivi.
- **Movimento.** Risposta locale 120–180 ms. Nessuna animazione decorativa sul primo fotogramma della sveglia. Con animazioni ridotte, aggiornare lo stato subito. La riproduzione delle prove di memoria ha avvio, ripetizione e un canale equivalente accessibile.

## Come cambiano le schermate

| Superficie | Prima informazione | Composizione e stati |
| --- | --- | --- |
| **Oggi** | Prossima sveglia, giorno e ora | L’ora e l’esito dei requisiti essenziali si leggono nel primo schermo. Una sequenza che sta suonando prende la precedenza e offre «Apri prova». Fra due richiami, mostrare la fase e il prossimo evento. Con orari coincidenti esporre il conteggio e la scelta delle routine. Nel vuoto «Nessuna sveglia attiva» e «Vai alle routine». Mostrare il saluto del fine settimana dopo le informazioni operative. |
| **Routine** | Stato e prossima ora di ciascuna routine | Righe con nome, giorni, ora reale quando attiva e stato scritto. Il nome apre il dettaglio, l’interruttore cambia lo stato, il menu raccoglie rinomina, duplicazione ed eliminazione. Durante una pausa protetta, mantenere lo stato precedente finché la prova è risolta. |
| **Dettaglio routine** | «In pausa» o «Attiva», poi orario pertinente | Distinguere «Prima sveglia» da «Prossimo richiamo». La linea temporale elenca tutte le fasi, con inizio, fine esclusa e frequenza o orario fisso. Dare risalto alla fase corrente con testo e linea. Aprire il suo editor dalla riga. Rendere raggiungibili dalla pagina aggiunta, anteprima, giorni, gestione stati, vibrazione e prove. |
| **Editor e anteprime** | Intervallo o stato che si sta modificando | Mostrare il riepilogo orario accanto a inizio, durata e frequenza. Esplicitare il giorno successivo se si passa la mezzanotte. Dare a «Salva» e «Annulla» posizioni stabili. Messaggi di validazione sotto il campo. Le prove silenziose e la prova sonora a 12 secondi hanno titoli distinti. |
| **Sveglia e prove** | Verbo e oggetto della prova | Allineare titolo e compito a sinistra. Fase, nome, orario e richiami in attesa sono contesto. Un’azione primaria per fase della prova. Se la scelta adattiva è registrata, mostrarne il motivo in una riga di contesto. Dopo la soluzione far apparire «Spegni solo questa» mantenendo evidente «Ferma la mattina». Con un richiamo già in corso oltre la fine programmata mostrare lo stato reale e l’alternativa ora disponibile. |
| **Fotocamera** | Oggetto richiesto e anteprima utilizzabile | Portare «Scatta» e luce vicino all’inquadratura utile. Prevedere preparazione, permesso mancante, errore, analisi, riconoscimento e nuovo tentativo. Dire cosa fare con un’istruzione breve. Legare la disponibilità della matematica alla scadenza della sequenza già calcolata. Le foto sono elaborate sul dispositivo. |
| **Abitudini** | «Prima risposta», periodo e campione | Tenere filtri 7, 30 e 90 giorni e filtro routine in una zona compatta. Usare il conteggio campione accanto alla mediana e al dato Panic Mode. Distinguere carico, vuoto, dati insufficienti, storico in pausa ed errore. Offrire grafici, tabella, sessioni e CSV. Indicare che la risposta alla sveglia è l’evento osservato. |
| **Impostazioni** | «Stato della sveglia» | Esiti specifici per volume sveglia, notifiche, schermo intero e sveglie precise. Poi raggruppare preferenze sotto «Suono», «Privacy e storico», «Risveglio adattivo», «Backup e ripristino», «Prove». Alla riga audio affiancare stato di Non disturbare e risultato del controllo notturno, se conosciuto. Richiedere conferma per cancellazione e importazione sostitutiva. |
| **Widget e notifiche** | Orario prossimo oppure stato in corso | Usare gli stessi nomi di stato e l’ora assoluta. La notifica in corso apre la sfida. Tra i richiami, una notifica singola apre la routine indicata e il riepilogo multiplo apre Oggi. Rispettare la scelta sull’esposizione dei nomi nello schermo bloccato. Usare un titolo generico nella vista pubblica. |

### Stati che devono avere parole diverse

| Condizione | Testo proposto |
| --- | --- |
| A calendario, domani | «Prossima sveglia» / «07:30» / «Domani, martedì 1 dicembre» |
| Requisito mancante | «Il volume sveglia è a zero» / «Apri impostazioni audio» |
| Richiamo attivo | «Sveglia in corso» / «Fotografa una forchetta» |
| Alternativa bloccata | «Matematica disponibile dalle 08:35» come informazione, con l’ora della sequenza |
| Alternativa disponibile | «Usa Matematica difficile» come azione secondaria |
| Luce o anteprima in errore | «La fotocamera non si avvia» / «Riprova» e stato della matematica, se pertinente |
| Prova accettata | «Prova riuscita» / «Spegni solo questa» |
| Stop dell’intera sequenza | «Ferma la mattina» / «Chiude i richiami di questa sequenza» |
| Controllo notturno verificato | «Non disturbare verificato» con esito audio e prossimo ripristino effettivamente pianificato, quando disponibili |
| Osservazioni insufficienti | «Dati ancora pochi» con il numero di sequenze del periodo |

Tagliare «A modo tuo», «Dal sonno al panico» e «FATTA PER CHI DICE “ANCORA UN MINUTO”». Usare «Opzioni», «Sequenza» e lo spazio liberato per l’informazione che segue. Togliere le frecce inserite nelle stringhe e usare, se utile, l’icona separata. Il limite tra fasi, l’ora di sblocco e la precisione delle statistiche restano informazioni operative.

## Regole di rilascio

1. **Primo sguardo.** Dal primo fotogramma di Oggi, identificare giorno, ora e ostacolo eventuale. Dal primo fotogramma della sveglia, identificare il compito, l’azione immediata e la routine. Verificare a 320 e 360 dp, prima di qualsiasi scorrimento o animazione. Obiettivo di progetto per una prova a freddo, tre secondi per riferire il compito o la prossima sveglia.
2. **Accessibilità.** Contrasto minimo effettivo 4,5∶1 per il testo operativo e 3∶1 per contorni, indicatori e icone necessari al compito. Bersagli reali di almeno 48 × 48 dp. Misurare sui componenti renderizzati. Provare TalkBack, focus da tastiera e carico visivo a font 100%, 130% e 200%, con testo esteso, layout orizzontale e margini di sistema. Forma, testo o stato devono rendere leggibile ogni segnale affidato al colore. [Android Views][android-views]
3. **Coerenza con il motore sveglia.** Ogni messaggio deve corrispondere allo stato. Verificare routine attiva e in pausa, più richiami, soluzione semplice e stop mattina, errore della fotocamera, sblocco della matematica prima e dopo il termine, anteprima e ritorno dalle impostazioni Android. Il countdown rimane disponibile e l’aggiornamento dei secondi evita annunci ripetuti.
4. **Suono, dati e privacy.** Distinguere sempre volume Sveglia da suoneria delle chiamate. Provare il ripristino audio a 09:40 dopo fine programmata 09:30 e a 08:47 dopo sblocco risolutivo 08:37. Verificare esiti del backup, importazione con conferma, storico con dati fittizi isolati e notifica pubblica senza nomi con l’opzione privacy attiva. [Comportamento del motore][wake-pr]
5. **Revisione contro l’effetto generico.** Via le etichette decorative, i gradienti ornamentali, i badge senza stato, i riquadri annidati e le icone usate come riempitivo. Ogni eccezione compositiva cita la schermata, la funzione svolta e una prova leggibile. Un difetto di accesso, correttezza o privacy blocca il rilascio. [Criteri Hallmark][hallmark]

### Ordine di esecuzione

1. Congelare le schermate di partenza con gli stessi scenari di prova e isolare i token nativi in `res/values`. Partire da `Ui.java`, `AppShell.java` e dallo schermo sveglia.
2. Portare a termine Oggi, la prova e la fotocamera come unico percorso verificabile. Poi ricomporre Routine, editor e Abitudini. Chiudere con Impostazioni, widget e notifiche, riusando nomi di stato e colori.
3. Confrontare prima e dopo con gli stessi dati. Eseguire build e lint Android e le suite del progetto per navigazione, sveglia, protezioni, fotocamera, accessibilità e storico. Per la revisione del layout salvare i PNG dell’emulatore con dimensione, font, scenario e build. I controlli web di Hallmark servono ai riferimenti HTML e CSS. Per l’app valgono rendering Android e prove sui flussi.

[hallmark]: https://github.com/Nutlope/hallmark/blob/04977e15f3dfd6ee4b74c887dac3eb52665d6c92/skills/hallmark/references/gates.md
[android-access]: https://developer.android.com/design/ui/mobile/guides/foundations/accessibility
[android-views]: https://developer.android.com/guide/topics/ui/accessibility/views/apps-views
[wake-pr]: https://github.com/lucavalentebit/panik-attak/pull/3
[habits-old]: docs/images/abitudini-alpha5.png
[ui]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/Ui.java#L11-L22
[lens]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/ObjectTestActivity.java#L60-L79
[camera-gate]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/PuzzleView.java#L67-L75
[camera-start]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/PuzzleView.java#L25-L44
[puzzle]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/PuzzleView.java#L53-L63
[today]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/TodayPage.java#L69-L90
[today-running]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/TodayPage.java#L40-L59
[ready]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/MainActivity.java#L303-L306
[alarm]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/AlarmActivity.java#L30-L39
[widget]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/TodayWidget.java#L54-L75
[routine-detail]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/MainActivity.java#L224-L262
[carousel]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/PhaseCarousel.java#L73-L122
[settings]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/SettingsPage.java#L63-L102
[habits]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/HabitsPage.java#L44-L62
[chart]: https://github.com/lucavalentebit/panik-attak/blob/70635a581cbf91bbec4eedc260b44236df95fabf/app/src/main/java/it/panikattak/app/HabitChart.java#L31-L52
