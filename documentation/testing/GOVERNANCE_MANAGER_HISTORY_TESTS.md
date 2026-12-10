# Test dei Governance Manager basati sulla history

> Documenta i test del package `it.cnr.iasi.saks.groucho.gm_history` (modulo `groucho-lab`):
> cosa verificano, come sono costruiti e come vanno eseguiti.

## 0. Cosa si testa

Un Governance Manager (GM) decide, ogni volta che un metodo strumentato viene invocato, se
attivare una sessione di test in-vivo. I GM *basati sulla history* attivano la sessione **solo se
lo stato dell'oggetto strumentato non è mai stato visto prima**. La memoria degli stati visti non
sta nel GM ma nel server REST `groucho-lsh-rest` (vedi [`LSH.md`](../LSH.md)).

| Classe (`src/main/java/.../gm_history/`) | Ruolo |
|---|---|
| `AbstractGovernanceManagerHistory` | Template: `evaluateActivation` → `carveState` → `processState` → `decideActivation` (`isStateUnknown`); dopo la sessione `doInvivoTestingSession` chiama `markState` |
| `GovernanceManagerBasic` | `processState` = identità; client `StateObserverRestClient` (`POST /isunknown`, `POST /mark`) |
| `GovernanceManagerByHistory_HASH` | `processState` = hash FNV-1a a 64 bit, in esadecimale (16 caratteri); client `StateObserverLSHRestClient` (`GET /isunknown/{s}`, `PUT /mark/{s}`) |
| `GovernanceManagerQueuedByHistory` | Estende `GovernanceManagerBasic` con coda di dimensione k e modalità probabilistica. **Non ha test dedicati** (vedi §7) |

Il contratto comune, ricavato dal codice di `AbstractGovernanceManagerHistory`:

1. `evaluateActivation(null)` → `false`.
2. Lo stato viene ricavato con `new StateCarver(context).carveAllFields()` a **ogni** valutazione.
3. `evaluateActivation` restituisce `true` se e solo se il server considera nuovo lo stato processato.
4. La sola valutazione **non** marca lo stato: lo marca `doInvivoTestingSession` dopo aver eseguito il test in-vivo.
5. Qualunque eccezione (es. server irraggiungibile) → `false`, cioè nessuna sessione.

---

## 1. File di test

Tutti in `groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/gm_history/`.

| File | Tipo | Ruolo |
|---|---|---|
| `AbstractGovernanceManagerHistoryTest_IT` | suite astratta | Contiene i test del contratto comune e la gestione del server di test |
| `GovernanceManagerBasicTest_IT` | suite concreta | Esegue la suite su `GovernanceManagerBasic` + test specifico di `processState` |
| `GovernanceManagerByHistory_HASHTest_IT` | suite concreta | Esegue la suite su `GovernanceManagerByHistory_HASH` + test sull'hash |
| `GMHistoryTestClass` | fixture | Oggetto "strumentato" il cui stato viene ricavato dallo `StateCarver` |
| `GMHistoryDummyInvivoTest` | fixture | Test in-vivo fittizio invocato per riflessione; conta le invocazioni |

### 1.1 Schema: test polimorfici

La suite astratta dichiara un unico metodo astratto:

```java
protected abstract AbstractGovernanceManagerHistory createGovernanceManager();
```

Ogni sottoclasse concreta lo implementa restituendo il proprio GM e **eredita tutti i test**
della suite. Così ogni GM concreto viene verificato contro lo stesso contratto, e un nuovo GM
basato sulla history si testa scrivendo solo una sottoclasse di poche righe:

```
AbstractGovernanceManagerHistoryTest_IT   (11 test sul contratto)
 ├── GovernanceManagerBasicTest_IT          → new GovernanceManagerBasic()           (+1 test)
 └── GovernanceManagerByHistory_HASHTest_IT → new GovernanceManagerByHistory_HASH()  (+3 test)
```

Totale: 11 × 2 + 1 + 3 = **26 test**.

I test chiamano direttamente metodi `protected` (`processState`, `markState`,
`doInvivoTestingSession`): è possibile perché le classi di test stanno nello **stesso package**
delle classi testate.

### 1.2 Le fixture

**`GMHistoryTestClass`** — tre campi, solo primitivi e stringhe:

```java
private int context_to_add;
private String label;
private boolean flag;
```

Con soli tipi semplici lo stato prodotto dallo `StateCarver` dipende esclusivamente dai valori
impostati dal test (niente riferimenti a oggetti con stato proprio o hash di identità). I setter
servono al test che modifica l'oggetto dopo averlo marcato.

**`GMHistoryDummyInvivoTest`** — espone `invivoTestMethod(Context)`, che il
`SimpleGovernanceManager` (superclasse dei GM history) trova e invoca per riflessione usando
`context.getInvivoTestClass()` e `context.getInvivoTest()`. Il metodo incrementa un
`AtomicInteger` statico; `getInvocations()` e `resetInvocations()` permettono di verificare che la
sessione in-vivo sia stata davvero eseguita.

**Il `Context`** viene costruito da `createContext(obj)`:

```java
new Context(obj, obj.getClass().getName(), "instrumentedMethod",
            GMHistoryDummyInvivoTest.class.getName(), "invivoTestMethod");
```

Nessuna strumentazione bytecode è necessaria: il test costruisce a mano il `Context` che
normalmente creerebbe l'agente GROUCHO, e chiama direttamente `evaluateActivation` /
`doInvivoTestingSession`.

---

## 2. Il server di test

I test sono **di integrazione**: parlano con un vero `groucho-lsh-rest`. Per non sporcare la
history degli esperimenti (server sulla porta **8080**) la suite usa un server dedicato.

### 2.1 Separazione dal server degli esperimenti

| | Server esperimenti | Server di test |
|---|---|---|
| Porta | 8080 | **8081** (`TEST_SERVER_PORT`) |
| URL | `http://localhost:8080/groucho-state-observer` | `http://localhost:8081/groucho-state-observer` |
| Directory di lavoro (contiene `bucket.data`, `count.data`) | quella da cui viene lanciato | `groucho/lsh-test-server/` |

Il server salva la history nella propria directory di lavoro, quindi due istanze avviate da
directory diverse hanno history indipendenti. Lo script
`groucho-lab/src/test/resources/scripts/start-lsh-test-server.sh` si rifiuta di partire sulla porta
8080 (`exit 1`).

### 2.2 Come i GM trovano il server

`AbstractGovernanceManagerHistory.createClientFactory()` legge
`groucho.lsh.rest_client.urlBasePath` in quest'ordine:

1. system property (`-D...`);
2. file di configurazione groucho (`PropertyUtil`);
3. default del client (`http://localhost:8080/groucho-state-observer`).

La suite imposta la **system property** prima che qualunque GM venga creato, quindi la
configurazione su file e il default 8080 non vengono mai raggiunti durante i test.

### 2.3 Ciclo di vita (`@BeforeClass` / `@AfterClass`)

`setUpTestServer()` — eseguito una volta per ciascuna classe concreta:

1. Se `groucho.lsh.rest_client.urlBasePath` non è impostata, la imposta a `TEST_SERVER_URL_BASE_PATH` (porta 8081).
2. `isServerReachable(url)`: crea un client e chiama `isStateUnknown("probe_<nonce casuale>")`. È una chiamata in sola lettura, non marca nulla.
   - **raggiungibile** → usa il server così com'è e **non lo fermerà** alla fine (`testServerProcess` resta `null`);
   - **non raggiungibile con un URL personalizzato** → `Assert.fail`: con un indirizzo diverso da quello di default il server va avviato a mano;
   - **non raggiungibile sull'URL di default** → `startTestServer()`.
3. `startTestServer()`:
   - lancia `bash start-lsh-test-server.sh 8081` dalla directory del modulo `groucho-lab` (`user.dir`), con output rediretto su `groucho-lab/target/lsh-test-server.log`;
   - ogni 500 ms controlla: se il processo è morto → `fail` con l'exit code; se il server risponde → prosegue;
   - dopo 120 s senza risposta → ferma il processo e `fail`, indicando il log.

`tearDownTestServer()` → `stopTestServer()`: solo se il server è stato avviato dalla suite, invia
`destroy()` (SIGTERM) e, se non termina entro 15 s, `destroyForcibly()`. Lo script fa `exec java`,
quindi il processo avviato è direttamente la JVM del server e il segnale arriva a lei.

Il controllo iniziale è essenziale: senza server ogni `evaluateActivation` restituirebbe `false`
(l'eccezione viene catturata, §0 punto 5), e i test che si aspettano `false` passerebbero per il
motivo sbagliato.

Lo script `start-lsh-test-server.sh`:
- usa come JAR `groucho-lsh-rest/target/groucho-lsh-rest-1.0-SNAPSHOT-exec.jar` (quindi `groucho-lsh-rest` deve essere già compilato);
- imposta `PYTHONPATH` e `java.library.path` su `lsh-invivo/target/jep-inst` (JEP compilato dalla build di `lsh-invivo`);
- attiva `lsh-invivo/.venv` solo se esiste (in CI non serve).

---

## 3. Isolamento tra test: nonce casuali, nessun reset

La suite **non chiama mai `resetStateObserver()`**. Il reset cancellerebbe `bucket.data` e
`count.data`, cioè tutta la history del server, inclusi stati marcati da esecuzioni precedenti o
da altri usi del server sulla 8081.

L'isolamento si ottiene invece generando **stati mai visti** in ogni test. In `@Before setUp()`:

```java
this.defaultNonce   = randomNonce();   // 4 UUID concatenati senza '-' = 128 caratteri esadecimali
this.differentNonce = randomNonce();
GMHistoryDummyInvivoTest.resetInvocations();
this.gm = this.createGovernanceManager();
```

e gli oggetti vengono costruiti così:

| Factory | `context_to_add` | `label` | `flag` |
|---|---|---|---|
| `createDefaultObject()` | `1` | `"defaultLabel_" + defaultNonce` | `true` |
| `createDifferentObject()` | `-987654321` | `"aCompletelyDifferentLabel_" + differentNonce` | `false` |

Perché il nonce è così lungo: il server usa **LSH**, cioè riconosce come "già visti" anche stati
*simili*, non solo identici. Due esecuzioni della suite produrrebbero stati che differiscono solo
nel nonce; se il nonce fosse corto, il resto della stringa (nomi di classe e campi, uguali in ogni
esecuzione) dominerebbe e i due stati potrebbero finire nello stesso bucket LSH, facendo fallire
`unknownStateIsActivatedTest` alla seconda esecuzione. Con 128 caratteri casuali la parte casuale
domina la stringa ricavata dallo `StateCarver`.

Per lo stesso motivo l'oggetto "different" ha **tutti** i campi diversi e un nonce indipendente:
deve essere lontano dallo stato default anche per una misura di similarità, non solo diverso.

Nota per `GovernanceManagerByHistory_HASH`: il server riceve l'hash a 16 caratteri, non lo stato.
Due hash di stati diversi sono stringhe pseudo-casuali, quindi la similarità LSH tra loro è
casuale; anche qui stati diversi risultano di norma "nuovi".

Conseguenza: gli stati marcati dai test **restano sul server** di test (in
`groucho/lsh-test-server/`), che cresce a ogni esecuzione. Per ripartire da zero basta cancellare
quella directory con il server fermo.

L'helper `markContextState(manager, context)` marca uno stato **usando la stessa rappresentazione
del GM**:

```java
String carvedState = new StateCarver(context).carveAllFields();
manager.markState(manager.processState(carvedState));
```

così per `GovernanceManagerBasic` viene marcato lo stato grezzo, per `_HASH` il suo hash, e la
successiva `evaluateActivation` interroga il server con la stessa chiave.

---

## 4. Test del contratto comune (`AbstractGovernanceManagerHistoryTest_IT`)

Eseguiti per **ogni** GM concreto. Schema *Arrange / Act / Assert*.

### 4.1 `nullContextIsNotActivatedTest`
- **Azione:** `evaluateActivation(null)`.
- **Atteso:** `false`.
- **Verifica:** il ramo di guardia iniziale; nessuna chiamata al server.

### 4.2 `unknownStateIsActivatedTest`
- **Preparazione:** `Context` su un oggetto default (nonce nuovo → stato mai visto).
- **Azione:** `evaluateActivation`.
- **Atteso:** `true`.
- **Verifica:** il caso base, uno stato nuovo attiva la sessione. È anche il test che rileva un server "contaminato" o un nonce troppo debole (§3).

### 4.3 `markedStateIsNotActivatedTest`
- **Preparazione:** marca lo stato con `markContextState`.
- **Azione:** `evaluateActivation` sullo stesso `Context`.
- **Atteso:** `false`.
- **Verifica:** il caso duale, uno stato già noto non attiva la sessione.

### 4.4 `markedStateIsNotActivatedMultipleChecksTest`
- **Preparazione:** come 4.3.
- **Azione:** 5 (`MULTIPLE_CHECKS`) valutazioni consecutive.
- **Atteso:** `false` ogni volta (il messaggio indica il numero del controllo fallito).
- **Verifica:** la risposta è stabile; interrogare il server non "consuma" né altera la marcatura.

### 4.5 `stateMarkedByInvivoSessionIsNotActivatedTest`
È l'unico test che percorre il **flusso reale** del GM, senza marcare a mano.
1. `evaluateActivation(context)` → atteso `true` (stato nuovo). In questa chiamata il GM salva lo stato processato nel campo `processedState`.
2. `doInvivoTestingSession(context)`: la superclasse `SimpleGovernanceManager` invoca per riflessione `GMHistoryDummyInvivoTest.invivoTestMethod`, poi il GM marca `processedState` sul server.
3. Atteso `GMHistoryDummyInvivoTest.getInvocations() == 1`: il test in-vivo è stato davvero eseguito, una volta.
4. `evaluateActivation(context)` → atteso `false`.

- **Verifica:** il ciclo valuta → esegui → marca, e che la marcatura avvenga sulla stessa chiave usata nella valutazione.

### 4.6 `evaluationDoesNotMarkStateTest`
- **Azione:** 5 valutazioni dello stesso stato nuovo, senza sessioni.
- **Atteso:** `true` ogni volta.
- **Verifica:** `evaluateActivation` è in sola lettura. Se marcasse lo stato, la seconda valutazione restituirebbe `false` e uno stato valutato ma non testato (es. sessione scartata) non verrebbe mai più testato.

### 4.7 `equivalentObjectIsNotActivatedTest`
- **Preparazione:** marca lo stato di un oggetto default.
- **Azione:** valuta un `Context` su una **nuova istanza** di default (stessi valori, stesso nonce del test).
- **Atteso:** `false`.
- **Verifica:** la history si basa sullo **stato** (valori dei campi), non sull'identità dell'oggetto.

### 4.8 `differentStateIsActivatedTest`
- **Preparazione:** marca lo stato default.
- **Azione 1:** valuta un oggetto "different" → atteso `true`.
- **Azione 2:** rivaluta il `Context` marcato → atteso `false`.
- **Verifica:** il server distingue stati diversi (nessun falso positivo di similarità per stati lontani) e la presenza di altri stati non altera quelli già noti.

### 4.9 `objectModifiedAfterMarkingIsActivatedTest`
1. Marca lo stato di un oggetto default; controlla che `evaluateActivation` dia `false`.
2. Modifica **lo stesso oggetto** con i setter, copiando i valori di un oggetto "different".
3. Rivaluta **lo stesso `Context`** → atteso `true`.

- **Verifica:** lo stato viene ricavato dall'oggetto vivo a ogni valutazione e non viene memorizzato nel `Context` o nel GM. È il comportamento che serve in-vivo, dove lo stesso oggetto attraversa stati diversi nel tempo.

### 4.10 `historyIsSharedAmongManagerInstancesTest`
- **Preparazione:** marca uno stato con `this.gm`.
- **Azione:** crea un **secondo** GM con `createGovernanceManager()` e valuta lo stesso `Context`.
- **Atteso:** `false`.
- **Verifica:** la history è sul server, non nell'istanza del GM: GM diversi (o JVM diverse, o esecuzioni successive) condividono lo stesso insieme di stati noti.

### 4.11 `processStateIsDeterministicTest`
- **Azione:** `processState` sullo stesso stato ricavato, con `this.gm` e con una seconda istanza.
- **Atteso:** risultato non `null` e uguale nei due casi.
- **Verifica:** la trasformazione è deterministica tra istanze; condizione necessaria perché 4.3 e 4.10 funzionino (stessa chiave in marcatura e interrogazione).

---

## 5. Test specifici per GM

### 5.1 `GovernanceManagerBasicTest_IT`

**`processStateIsIdentityTest`** — `processState(carvedState)` deve restituire esattamente
`carvedState`. Il Basic invia lo stato grezzo al server, che applica l'LSH sulla stringa
completa.

### 5.2 `GovernanceManagerByHistory_HASHTest_IT`

**`processStateKnownVectorsTest`** — confronta l'implementazione con i vettori di riferimento
dell'algoritmo FNV-1a a 64 bit:

| Input | Atteso |
|---|---|
| `""` | `cbf29ce484222325` (offset basis) |
| `"a"` | `af63dc4c8601ec8c` |
| `"foobar"` | `85944171f73967e8` |

Garantisce che l'hash sia quello standard (costanti e ordine XOR/moltiplicazione corretti) e
quindi **stabile tra JVM ed esecuzioni**: requisito necessario perché il server salva gli stati su
disco e un hash che cambiasse tra esecuzioni renderebbe inutile la history.
Nota: l'implementazione itera sui `char` (UTF-16), non sui byte UTF-8; per input ASCII come questi
i due coincidono.

**`processStateIsHex64BitTest`** — l'hash di uno stato reale deve rispettare
`[0-9a-f]{16}`. Importante perché il valore viaggia **nel path** degli endpoint
`/isunknown/{s}` e `/mark/{s}`: niente `/`, spazi o altri caratteri da codificare, e lunghezza
fissa (`%016x` mantiene gli zeri iniziali).

**`differentStatesHaveDifferentHashesTest`** — lo stato default e quello "different" devono
avere hash diversi. Controllo di sanità: un hash costante o che ignora parte dell'input farebbe
passare i test del contratto in modo errato.

---

## 6. Esecuzione

### 6.1 Come vengono selezionati

I nomi finiscono in `_IT.java`, quindi:
- **surefire** (`mvn test`, include di default `*Test.java`, ecc.) **non** li esegue;
- **failsafe** (`mvn verify` / `mvn install`, include di default `**/*IT.java`) li esegue nella fase `integration-test`.

In `groucho-lab/pom.xml` failsafe gira sulla JRE strumentata di CROCHET
(`groucho-crochet/target/jre-inst/bin/java`) con gli agenti GROUCHO/CROCHET e
`-Dgroucho.config.file.location=.../testingConf.properties`. Questi test non dipendono dalla
strumentazione, ma ereditano quell'ambiente.

### 6.2 Comandi

Build completa (come in CI):

```bash
mvn -B clean install
```

Solo questi test, dal modulo `groucho-lab` (i moduli `groucho-lsh-rest` e `lsh-invivo` devono
essere già compilati, perché lo script usa i loro `target/`):

```bash
cd groucho-lab
JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64 \
  mvn test -Dtest='GovernanceManager*Test_IT' -DfailIfNoTests=false
```

(`-Dtest` forza surefire ad eseguire anche classi che non seguono il suo pattern.)

Con un server già avviato a mano su un'altra porta:

```bash
bash src/test/resources/scripts/start-lsh-test-server.sh 9090   # in un altro terminale
mvn test -Dtest='GovernanceManager*Test_IT' -DfailIfNoTests=false \
  -Dgroucho.lsh.rest_client.urlBasePath=http://localhost:9090/groucho-state-observer
```

Un server già in ascolto sulla 8081 viene riusato e lasciato acceso.

### 6.3 CI

`.github/workflows/ci.yml` esegue `mvn -B -ntp clean install` su push a `master` e
`feature/**`; failsafe include quindi questi test. In caso di fallimento vengono caricati come
artifact `**/target/failsafe-reports/` e `groucho-lab/target/lsh-test-server.log`.

### 6.4 Diagnosi dei fallimenti

| Sintomo | Causa probabile |
|---|---|
| `Start script of the test server not found` | test lanciati da una directory diversa da `groucho-lab` (`user.dir`) |
| `The test server exited during startup (exit N)` | JAR `groucho-lsh-rest` o `lsh-invivo/target/jep-inst` mancanti, porta occupata: vedi `target/lsh-test-server.log` |
| `did not answer within 120000 ms` | avvio lento di Spring Boot/JEP; vedi il log |
| `Test groucho-lsh-rest server not reachable on <url>` | URL personalizzato senza server avviato a mano |
| Solo `unknownStateIsActivatedTest` / `differentStateIsActivatedTest` falliscono | falso positivo LSH: stato nuovo giudicato simile a uno già marcato. Controllare i nonce o pulire `groucho/lsh-test-server/` |
| Tutti i test che si aspettano `true` falliscono, quelli con `false` passano | il GM non raggiunge il server (eccezione catturata → `false`); cercare `server error:` nell'output |

---

## 7. Cosa non è coperto

- **`GovernanceManagerQueuedByHistory`**: nessun test. Restano da verificare la coda (k, richieste scartate a coda piena, ordine FIFO, attesa/non attesa, rientranza dal thread che serve la coda), la modalità probabilistica (riproducibilità con seed, p = 0 e p = 1, nessuna chiamata a `markState`), la validazione dei parametri del costruttore e la lettura della configurazione.
- **Server irraggiungibile durante il test**: il ramo `catch` di `evaluateActivation` (→ `false`) e quello di `doInvivoTestingSession` (marcatura fallita senza propagare l'eccezione) non sono esercitati esplicitamente.
- **`carveState` che restituisce `null`**: ramo previsto per le sottoclassi, non coperto.
- **Concorrenza**: nessun test con più thread che valutano/marcano in parallelo.
- **Soglia di similarità LSH**: i test usano stati o identici o molto lontani; il comportamento su stati *quasi* uguali (il caso per cui esiste l'LSH) non è verificato.
- **Persistenza**: si verifica la condivisione tra istanze nella stessa JVM, non che la history sopravviva al riavvio del server.
