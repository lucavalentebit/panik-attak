# Contratto di sicurezza e privacy di Panik Attak

**Ambito:** app Android per telefono e tablet. **Riferimento dell’audit:** Alpha 9, commit `af96e70`. Le sezioni seguenti definiscono i requisiti da implementare e verificare per la beta. Lo stato della Alpha è indicato separatamente.

Applica questo contratto quando modifichi sveglie, fotocamera, adattamento, storico, esportazione, ripristino o distribuzione. Ogni modifica deve rispettare le scelte privacy già salvate e preservare i dati esistenti durante l’aggiornamento.

## Decisione sulla crittografia post-quantum

Mantieni l’app offline. Per il backup manuale portabile usa cifratura simmetrica autenticata **AES-256-GCM**, con la chiave derivata da una frase segreta tramite **Argon2id**. Il ripristino usa la stessa frase su un altro dispositivo. Questo flusso non richiede uno scambio di chiavi pubbliche. Aggiungere ML-KEM o una firma post-quantum qui introdurrebbe dipendenze e gestione di nuove chiavi senza proteggere i dati dalle esposizioni individuate nell’audit. Con un archivio rubato, la qualità della frase segreta e il costo dei tentativi offline contano quanto la scelta dell’algoritmo.

Se il prodotto aggiungerà sincronizzazione, invio a un destinatario tramite chiave pubblica o copie a lungo termine soggette a un requisito esterno, rivaluta il rischio di raccolta oggi e decifratura futura. Affida l’eventuale migrazione post-quantum al protocollo e alle librerie compatibili con i destinatari. La firma degli aggiornamenti APK segue le regole Android e mantiene la continuità con il certificato delle versioni distribuite.

Riferimenti: [NIST, FAQ post-quantum](https://csrc.nist.gov/Projects/Post-Quantum-Cryptography/faqs), [NIST FIPS 203, ML-KEM](https://csrc.nist.gov/pubs/fips/203/final), [Android, crittografia](https://developer.android.com/privacy-and-security/cryptography), [RFC 9106, Argon2id](https://www.rfc-editor.org/rfc/rfc9106.html).

## Comportamento richiesto

### 1. Sveglia, fotocamera e blocco schermo

- Mantieni consegna, soluzione e stop utilizzabili senza rete, account, richieste di consenso sullo storico o password del backup. Mantieni la consegna dopo il riavvio prima del primo sblocco. Lascia fuori dal percorso della sveglia cifratura degli archivi, manutenzione dello storico e calcolo adattivo.
- Richiedi la fotocamera durante la configurazione della prova, con un’anteprima che l’utente avvia. Controlla disponibilità e permesso prima di attivare la prova o applicare un adattamento; conserva la prova configurata se l’adattamento verso la fotocamera è indisponibile.
- Se la fotocamera smette di funzionare a prova già assegnata, mostra la causa quando nota, offri il ripristino del permesso o un tentativo di riapertura. Mantieni la scadenza originale. Nel caso di una scadenza alle 09:30, la matematica resta nascosta e rifiutata fino a quell’ora su tutti i percorsi protetti. Alla scadenza compare anche a schermata già aperta.
- Elabora le immagini in memoria sul dispositivo. Limita anteprima e foto alla schermata della prova, applica `FLAG_SECURE` a quella finestra, rilascia la camera e rimuovi l’immagine quando l’attività passa in secondo piano. Gli esiti tardivi di uno scatto devono essere ignorati dopo l’uscita. Escludi immagini, fotogrammi, metadati EXIF e contenuto delle risposte da file, storico, log e backup.
- Usa la stessa preferenza per i nomi su tutti i contenuti esposti a telefono bloccato, comprese schermate di sfida, notifiche e widget su superfici accessibili da bloccato. Di default mostra una dicitura generica e lascia visibile l’istruzione necessaria a completare la prova. Le schermate di configurazione, storico e export richiedono un dispositivo sbloccato.
- Conserva in Direct Boot solo programmazione e stato operativo indispensabili alla sveglia e alla suoneria opzionale. Tieni nomi personalizzati, storico dettagliato e profilo adattivo nello spazio protetto dalle credenziali. Prima del primo sblocco usa nomi generici e, se necessario per la continuità statistica, una coda minima e temporanea di eventi senza nomi o configurazioni.

Riferimenti: [Android Direct Boot](https://developer.android.com/privacy-and-security/direct-boot), [protezione delle schermate](https://developer.android.com/security/fraud-prevention/activities).

### 2. Storico, adattamento e cancellazione

- Per le nuove installazioni chiedi se conservare lo storico alla prima apertura di Abitudini. Proponi 90 giorni e mantieni le scelte 30/90/365. Rispetta le impostazioni delle installazioni esistenti. Spiega che 30 giorni possono ridurre i campioni disponibili per l’adattamento.
- Mantieni un interruttore distinto e disattivato di default per l’adattamento. Usa solo eventi comparabili di richiami reali, nella stessa routine e fascia oraria, entro la finestra di 42 giorni. Elabora tutto sul dispositivo. Le soglie restano determinate dal codice e l’adattamento interessa solo i richiami matematici di Panic Mode idonei.
- Conserva solo i campi necessari alla pianificazione, alle statistiche documentate o alla decisione adattiva. Elimina gli eventi oltre il limite scelto. Disattivare lo storico ferma la raccolta e l’adattamento. Cancellarlo rimuove anche la coda e la cache adattiva. Serializza cancellazione, scritture e importazioni, così un lavoro già in corso non reinserisce eventi cancellati.
- Indica nella conferma di cancellazione quali dati locali spariscono e dove gestire le copie esportate o conservate dal sistema. Le vecchie copie possono ancora contenere lo storico; un ripristino manuale deve chiedere se importarlo.

### 3. Backup automatico e trasferimento

- Mantieni il ripristino di routine e impostazioni con Android Backup per i dispositivi compatibili. Includi solo un elenco esplicito di dati durevoli. Tieni fuori da trasferimento e cloud coda dei richiami, risposte, timer attivi, cache adattiva, identificatori temporanei e stato della suoneria in corso. In caso di ripristino di una vecchia copia, pulisci questi campi prima di riprogrammare gli allarmi.
- Rendi separata ed esplicita l’inclusione dello storico nel backup Android, inizialmente disattivata. Applica la scelta ai dati consegnati al trasporto. Per esempio, usa un’istantanea consentita e rimuovila quando l’utente revoca la scelta o cancella lo storico. Un interruttore da solo lascia invariato ciò che il sistema riceve se i file originali rimangono inclusi.
- Su Android 12+ usa `disableIfNoEncryptionCapabilities="true"` per il cloud. Su Android 9–11 richiedi il flag `clientSideEncryption` nelle regole cloud e verifica a parte il trasferimento diretto. Su Android 8/8.1 e sui trasporti che non soddisfano il requisito escludi le copie cloud dei dati utente e offri il backup portabile cifrato. Verifica le regole effettive sul trasporto usato. Spiega che l’utente può conservare una copia manuale quando Android Backup non è disponibile.

Riferimenti: [Android Auto Backup](https://developer.android.com/identity/data/autobackup), [raccomandazioni di sicurezza per i backup](https://developer.android.com/privacy-and-security/risks/backup-best-practices).

### 4. Archivi portabili e importazione

- Offri **Routine e impostazioni** come ambito predefinito. L’utente può includere esplicitamente lo storico. Cifra entrambi gli ambiti quando esporti un backup portabile. Il CSV delle statistiche resta un’azione separata e volontaria: prima del selettore file, indica che è leggibile e che la cartella scelta può essere sincronizzata dal provider.
- Chiedi la frase segreta solo quando crei o apri un archivio. Spiega che serve per recuperare il file dopo una reinstallazione o su un altro telefono. Non usare una chiave legata esclusivamente al Keystore del dispositivo per l’unica copia portabile. Chiavi e frasi segrete devono restare fuori da preferenze, log, analytics e backup.
- Usa un’implementazione mantenuta di Argon2id e le primitive Android per AES-256-GCM. Versiona l’archivio. Autentica intestazione, versione e parametri, usa un salt casuale di almeno 128 bit per archivio, un nonce fresco di 96 bit e un tag di 128 bit. Fissa un profilo KDF documentato e misurato sul dispositivo di fascia bassa supportato; accetta solo i profili previsti e limita dimensioni, conteggi e costo della derivazione prima di elaborare il file. Esegui il lavoro fuori dal thread dell’interfaccia. Gli errori devono lasciare disponibile la copia precedente.
- Autentica l’archivio per intero prima di usarne il contenuto. Valida schema, identificatori, orari, fuso, limiti e riferimenti degli eventi. Fai vedere quali routine saranno sostituite o riattivate, e chiedi separatamente se unire lo storico. Mantieni l’import dei JSON precedenti dietro una scelta esplicita che li identifichi come copie non protette.
- Blocca il ripristino mentre è attiva una sequenza protetta e ricontrolla al momento dell’applicazione. Prepara le modifiche prima di scrivere. Coordinando preferenze, database e scheduler, applica l’intero ripristino oppure recupera lo stato precedente anche dopo interruzione del processo. Riprogramma gli allarmi solo quando la configurazione importata è valida e acquisita; un tentativo ripetuto non deve duplicare dati o richiami.

## Verifica prima della beta

| Area | Criterio di accettazione |
| --- | --- |
| Sveglia e fotocamera | Avvio dopo riavvio e prima del primo sblocco, prova funzionante a schermo bloccato, permesso negato o revocato, fotocamera bloccata dal sistema, matematica assente alle 09:29 e disponibile alle 09:30. Verifica che nessuna immagine resti nei recenti o negli archivi. |
| Storico e adattamento | Nuova installazione, aggiornamento con preferenze esistenti, passaggio da 365 a 30 giorni, cancellazione con attività in coda e adattamento disattivato. Verifica che i dati rimossi non generino nuove raccomandazioni. |
| Backup Android | Verifica su Android 8/8.1, 9–11 e 12+ dove applicabile, con e senza blocco schermo, trasporto cloud e trasferimento diretto. Prova disinstallazione e reinstallazione, consenso storico acceso/spento e ripristino da copia precedente. Ispeziona quali file sono stati trasferiti. |
| Archivio portabile | Esporta e ripristina su un secondo dispositivo. Prova frase errata, file troncato o alterato, schema sconosciuto, file oltre i limiti, sequenza in corso e interruzione a metà ripristino. Routine, storico e prossima sveglia devono restare coerenti. |
| Build e informativa | Controlla manifest effettivo di telefono e tablet, permessi minimi e assenza di dati sensibili nei log. Prima di Google Play allinea informativa, schermate delle impostazioni e scheda Sicurezza dei dati al comportamento verificato, compresi backup di sistema e copie scelte dall’utente. |

Riferimenti: [Google Play, dati utente](https://support.google.com/googleplay/android-developer/answer/10144311), [Sicurezza dei dati](https://support.google.com/googleplay/android-developer/answer/10787469).

## Evidenza di partenza

Nella Alpha 9, il manifest dei due APK non dichiara `INTERNET`. La prova fotografica elabora lo scatto in memoria e l’adattamento opera sullo storico locale. Sono già presenti controllo dei permessi per l’adattamento, cancellazione dello storico e blocco del ripristino a sequenza in corso. I principali scostamenti da questo contratto sono backup JSON/CSV in chiaro, regole cloud precedenti ad Android 12, ripristino in due passaggi, storico attivo di default con 365 giorni, nomi visibili nella schermata della sveglia bloccata e assenza di protezione anti-cattura nella schermata fotografica.

Punti da cui partire: [backup manuale](app/src/main/java/it/panikattak/app/AppBackup.java), [ripristino](app/src/main/java/it/panikattak/app/MainActivity.java), [regole Android 11 e precedenti](app/src/main/res/xml/backup_rules.xml), [regole Android 12+](app/src/main/res/xml/data_extraction_rules.xml), [storico](app/src/main/java/it/panikattak/app/HabitHistory.java), [adattamento](app/src/main/java/it/panikattak/app/WakeAdaptation.java), [richiamo](app/src/main/java/it/panikattak/app/AlarmActivity.java) e [fotocamera](app/src/main/java/it/panikattak/app/ObjectTestActivity.java).
