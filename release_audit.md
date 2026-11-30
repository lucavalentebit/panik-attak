# Audit finale di pubblicazione — Panik Attak 3.0

**Verdetto iniziale: pubblicazione sospesa.** Questo file accompagna il candidato con le misure di [sicurezza e privacy](security_guidelines.md). Aggiorna l’esito quando i controlli sono stati eseguiti sullo stesso commit e sugli stessi binari che saranno distribuiti.

Registra commit, versione e versionCode, canale, package, SHA-256 dei file e del certificato, dispositivi, data e risultato di ogni prova. Le varianti esistenti sono `it.panikattak.app` per telefono e `it.panikattak.app.tablet` per il tablet. Decidi esplicitamente se il canale Play includerà una variante o entrambe. Un risultato senza evidenza resta da verificare.

## Blocchi di distribuzione già rilevati

| Controllo | GitHub APK | Google Play |
| --- | --- | --- |
| Continuità degli aggiornamenti | La build pubblicata deve aggiornare l’APK installato senza disinstallazione. Firma con l’identità originale e prova telefono e tablet separatamente. Certificato storico SHA-256 `12b4d56e7d15448031ffda1c109af7763503f6d9b297ad1eb7686c82bc3340e0`. | Definisci Play App Signing e verifica la compatibilità con chi arriva da GitHub, incluso il percorso di backup se le firme divergono. |
| SDK e binari nativi | Testa Android 8+; includi un dispositivo recente con pagine da 16 KB per la compatibilità reale. | Il progetto ha target 35; Play richiede 36 per nuovi invii e aggiornamenti. Il binario TensorFlow Lite 2.14 incluso negli APK iniziali usa segmenti ELF allineati a 4 KB su ARM64 e x86-64. Aggiorna toolchain e libreria, verifica l’allineamento ELF e ZIP e prova il riconoscimento sul dispositivo a 16 KB. |
| Identità della beta | Scegli nome, codice superiore alle versioni distribuite e checksum per i due APK. Mantieni il download precedente finché il sostituto è stato verificato. | Prepara AAB firmato, verifica il track di test e gli eventuali requisiti di accesso alla produzione dell’account. |
| Dichiarazioni e scheda store | Prepara note di rilascio, istruzioni per il ripristino e contatto assistenza. | Prepara informativa pubblica e in-app, Sicurezza dei dati, scheda e screenshot. Verifica in Play Console allarmi esatti, intent a schermo intero e dichiarazioni dei servizi in primo piano, compresa la suoneria notturna opzionale. |

Fonti: [target API](https://developer.android.com/google/play/requirements/target-sdk), [pagine da 16 KB](https://developer.android.com/guide/practices/page-sizes), [Play App Signing](https://developer.android.com/guide/app-bundle/faq), [allarmi e permessi sensibili](https://support.google.com/googleplay/android-developer/answer/16558241), [servizi in primo piano](https://support.google.com/googleplay/android-developer/answer/13392821), [Sicurezza dei dati](https://support.google.com/googleplay/android-developer/answer/10787469).

## Piano di verifica sul candidato

| Area | Condizioni di accettazione | Esito di partenza |
| --- | --- | --- |
| Build | Build release pulite di telefono e tablet, lint, manifest finale e permessi, dipendenze aggiornate e integrità delle librerie. Nessun `INTERNET`, debug disabilitato, certificato e checksum verificati sui file che saranno scaricati. | Integrazione da verificare sui binari firmati. |
| Sveglia | Sveglia esatta con schermo bloccato e dopo riavvio prima dello sblocco. Testa ora legale, cambio fuso, più routine, revoca dei permessi, stato audio in Non disturbare e protezioni durante la sequenza. La suoneria precedente torna alle 09:40 se la sequenza finisce alle 09:30 e alle 08:47 se viene chiusa alle 08:37. | Richiede regressione su sistema reale e OEM. |
| Fotocamera e adattamento | Prove reali di forchetta, cucchiaio e coltello, luce scarsa, sistema che blocca la camera o revoca tardiva, nessuna immagine nei recenti. L’alternativa matematica è assente alle 09:29 e compare alle 09:30 a UI aperta. L’adattamento opera solo sulle fasce idonee con permesso e storico attivi. | Ripetere sul candidato e su hardware reale. |
| Privacy e ripristino | Prova l’aggiornamento con routine, fasi e storico preesistenti. Verifica consenso, retention, cancellazione anche durante un’importazione, archivio cifrato su due dispositivi, errore di frase, corruzione e interruzione del processo. Misura tempo e memoria di Argon2id su un dispositivo di fascia bassa. Ripeti Android Backup su trasporti consentiti e negati con storico incluso/escluso. Verifica schermate e widget a telefono bloccato. | Verificare su trasporto reale, con interruzioni a livello di processo. Se Android ripristina una routine con prova fotografica priva di permesso, deve lasciarla in pausa e segnalarla in Oggi. |
| Grafica e accessibilità | Oggi, Routine, Abitudini, Impostazioni e richiamo su telefono a 320 dp e caratteri al 200%, tablet verticale e orizzontale, navigazione TalkBack e focus. Conferma che azioni e permessi restino leggibili e accessibili. | Matrice UI da completare. |
| Stabilità | Misura avvio, memoria e blocchi su Android 8, Android moderno e su almeno un dispositivo di fascia bassa. Controlla che fotocamera, backup e storico non degradino consegna o risposta della sveglia. Valuta consumo notturno e i dati disponibili in Android vitals. | Da verificare su hardware fisico. |
| Distribuzione | Installa da un link di prova con firma finale, fai un aggiornamento in-place per ciascun package, apri un archivio da una versione precedente e verifica la successiva sveglia. Prova il rollback operativo tramite una build di recupero compatibile e dati esistenti. | Firma e prova di aggiornamento pubblicabile ancora da attestare. |

## Evidenze di pre-audit

- Le build release non firmate per telefono e tablet sono riuscite con JDK 17. Il manifest degli APK non include `INTERNET`. Lint release riporta zero errori e conserva avvisi da riesaminare, tra cui stringhe non localizzate e scelte di accessibilità.
- Le suite JVM per il piano, la pianificazione, i puzzle, lo storico, l’adattamento e la suoneria sono passate. I controlli dell’archivio cifrato su JVM hanno verificato round-trip, salt e nonce nuovi, rifiuto della frase errata, manomissione dell’intestazione o del contenuto, troncamento e versione non riconosciuta.
- Su emulatore Android 15 sono passati 7 controlli di migrazione, 4 di adattamento, 18 per il ripristino da una copia precedente, 24 per l’archivio portabile cifrato e 27 per il flusso fotocamera con esiti fotografici simulati. Le prove di ripristino coprono il blocco a sveglia attiva, l’annullamento della preparazione dopo la cancellazione dello storico e l’assenza di duplicati. Resta da provare l’intero flusso attraverso l’interfaccia su due dispositivi e sull’APK firmato.
- L’analisi ELF del candidato conferma segmenti `LOAD` allineati a 4 KB. La verifica del riconoscimento su dispositivo configurato a 16 KB resta aperta.
- Lo scanner Play ha segnalato target e informativa, da risolvere prima dell’invio. La segnalazione sugli access token in preferenze è un falso positivo per il flusso della frase di backup: i caratteri sono tenuti in memoria e il campo esclude salvataggio e autofill. Confermare comunque che i dati personali dello storico e le etichette restino nel rispettivo spazio protetto.
- Esegui nuovamente le prove Android e di migrazione descritte sopra sul binario firmato. La suite strumentata `WakeReliabilitySmoke` prevede le modalità `portable`, `restore-stage`, `migration`, `adaptive` e `ringer`; `ObjectChallengeSmoke` copre la prova fotografica con esiti fotografici simulati. Per riprodurle, imposta `-PtestRunner=it.panikattak.app.<runner>` durante `assembleDebug assembleDebugAndroidTest` e invoca `adb shell am instrument -w` con il runner corrispondente su un emulatore usa e getta.

## Verdetto dell’auditor

- **Pubblicabile su GitHub** quando tutti i controlli applicabili sono passati e la firma di aggiornamento delle due varianti è verificata.
- **Pubblicabile su Google Play** quando sono passati anche target API, 16 KB, AAB, dichiarazioni, informativa, Sicurezza dei dati e requisiti del track.
- Registra eventuali problemi con priorità, impatto sull’utente, evidenza e prova da rieseguire. Un difetto nella consegna della sveglia, nella protezione dei dati o nella continuità dell’aggiornamento impedisce il via libera.
