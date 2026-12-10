# Percorso di sperimentazione su GROUCHO

Piano di studio pratico per prendere confidenza con GROUCHO: prima la lettura guidata del codice e dei casi del README, poi esperimenti sulle demo `Contatore`, infine gli esperimenti "veri" di `groucho-lab`.

Ogni esperimento ha la stessa struttura: **obiettivo → da leggere → passi → cosa osservare → domande a cui rispondere**. Le voci marcate ⚠️ *da verificare* sono comportamenti dedotti dalla lettura del codice e non ancora confermati da un'esecuzione.

---

## 0. Prerequisiti e strumenti

### Ambiente
```bash
export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64
export PATH=$JAVA_HOME/bin:$PATH
cd ~/tesi/groucho
```
- Java 8 è obbligatorio: la JRE strumentata di CROCHET è un OpenJDK 8.
- Build completa (la prima volta, o dopo modifiche a più moduli): `mvn clean install` (circa 4 minuti).
- Build veloce di un solo modulo: `mvn install -pl groucho-core -DskipTests` (oppure `-pl groucho-lab`, o `-pl groucho-core,groucho-lab`).
  - **Non** usare `-Dmaven.test.skip=true`: le demo stanno nei sorgenti di test e non verrebbero compilate.

### Le due demo di partenza
| | Versione annotata | Versione JSON |
|---|---|---|
| Modulo | `groucho-core` | `groucho-lab` |
| Package | `it.cnr.iasi.saks.invivoDemo` | `it.cnr.iasi.saks.invivoDemoJson` |
| Metodo testato | `Contatore.incrementa_annotated` (con `@TestableInVivo`) | `Contatore.incrementa_by_properties` (indicato nel JSON) |
| Lancio | `groucho-core/invivo-demo.sh [debug]` | `groucho-lab/invivo-demo-json.sh [debug]` |
| Configurazione | proprietà impostate nel `main` | `src/test/resources/invivoDemoJson/*.properties` e `model.json` |

### Debug con IntelliJ
1. Nel terminale **WSL**: `./invivo-demo.sh debug` oppure `./invivo-demo-json.sh debug` (attenzione: `debug` senza punto finale). Attendi la riga `Listening for transport dt_socket at address: 5005`.
2. In IntelliJ avvia la configurazione *Remote JVM Debug*: Attach, `localhost:5005`, *Use module classpath* = `<whole project>`.
3. La versione JSON impiega 10–15 secondi ad arrivare al codice della demo, perché carica tre agent.

**Breakpoint utili per tutto il percorso:**
- `AbstractGovernanceManager.runInvivoTestingSession`: il cuore della sessione in-vivo.
- `SimpleGovernanceManager.doInvivoTestingSession`: qui il test viene invocato via reflection.
- `RuntimeEnvironmentShield.applyCheckpointOnContext` / `applyRollbackOnContext`.
- `CrochetMethodVisitor.invokeCallback`: il punto d'ingresso dal codice iniettato.

### Diario degli esperimenti
Per ogni esperimento annota in un file (es. `~/tesi/diario.md`):
```
## Exx – titolo – data
Configurazione: ...
Cosa mi aspettavo: ...
Cosa è successo (output / log / debugger): ...
Differenze e spiegazione: ...
Materiale per la tesi: ...
```
Le differenze fra quello che ti aspettavi e quello che succede sono il materiale più utile per la tesi.

---

## Fase 1 – Lettura guidata

### L1. Il README
Leggi `README.md` per intero e annota, per ciascuna sezione, quale classe o file del repository la implementa:

| Sezione README | Dove guardare nel codice |
|---|---|
| Building / Java Home | `pom.xml` radice, `groucho-crochet/pom.xml` |
| About the Java Instrumentation | `groucho-core/.../instrument/AbstractClassTranformer.java` (pacchetti esclusi), proprietà `groucho.transformer.disable.classesList` |
| How to Enable Invivo Tests | `annotation/TestableInVivo.java`, `instrument/CrochetMethodVisitor.java` |
| Annotazione via JSON | `groucho-lab/.../lab/instrument/*`, `src/test/resources/modelResource.json`, `testingConf.properties` |
| Current Set of Properties | `config/PropertyUtil.java`, `tests/util/PropertyUtilNoSingleton.java` |
| About QA Aspects | modulo `groucho-sonar`, profilo `qaProfile` nel pom radice |
| How to Launch some Experiments | profili di `groucho-lab/pom.xml` (vedi Fase 3) |

### L2. Il flusso di una sessione in-vivo (in `groucho-core/src/main/java/it/cnr/iasi/saks/groucho/`)
Leggi in quest'ordine, seguendo una chiamata dall'inizio alla fine:
1. `instrument/Premain.java` → `GrouchoClassTransformer` → `GrouchoClassVisitor`: chi viene trasformato.
2. `instrument/CrochetMethodVisitor.java`: cosa viene iniettato all'inizio del metodo annotato (`this`, parametri, chiamata a `invokeCallback`).
3. `common/Context.java`: cosa riceve il test.
4. `callback/GovernanceManagerFactory.java`: come viene scelto il manager (proprietà `groucho.governance.manager.class`).
5. `callback/AbstractGovernanceManager.java`: lock, stati INACTIVE → ACTIVATING → ACTIVE, pausa dei thread, checkpoint e rollback.
6. `callback/SimpleGovernanceManager.java`: invocazione via reflection del test.
7. `isolation/RuntimeEnvironmentShield.java`: checkpoint e rollback con CROCHET.
8. `callback/SmarterGovernanceManager.java` + `common/StateCarver.java`: estrazione dello stato.

**Domande a cui saper rispondere alla fine:**
- In quale momento dell'esecuzione del metodo annotato parte il test: prima o dopo il corpo del metodo?
- Quali oggetti vengono messi sotto checkpoint?
- Cosa succede se una seconda sessione viene richiesta mentre la prima è in corso?

### L3. I test di `groucho-core` (`src/test/java/it/cnr/iasi/saks/groucho/`)
| Pacchetto | Cosa mostra | Classi chiave |
|---|---|---|
| `itTests` | contesto completo di un test in-vivo (girano con failsafe sulla JRE di CROCHET) | `SimpleContextTest_IT` |
| `performanceOverheadTest` | manager che attiva con probabilità, misura dell'overhead | `TestGovernanceManager_ActivationWithProbability`, `PerformanceOverheadTest_IT`, `DummyInvivoTest` |
| `carvingStateTests` | estrazione dello stato di oggetti con campi annidati, enum, primitivi | `SimpleCarvingStateTest`, `DummyClass`, `TestGovernanceManager_DenyActivation` |
| `threadSignalTests` | interazione con i thread (pausa e ripresa) | `SimpleThreadTest`, `SimpleThread`, `OtherSimpleThread` |
| `devTests` | test interni sull'instrumentazione | `CheckAllInterfacesTest`, `ExtractContructorNameTest` |

Nota: `TestGovernanceManager_DenyActivation` **nega sempre** l'attivazione. Serve solo a esercitare il carving dello stato, non è un esempio di uso normale.

Esecuzione mirata di un singolo test:
```bash
mvn install -pl groucho-core -DskipTests                                     # compila
mvn surefire:test -pl groucho-core -Dtest=SimpleCarvingStateTest              # unit test
mvn failsafe:integration-test -pl groucho-core -Dit.test=SimpleContextTest_IT  # integration test
```
Aggiungi `-Dmaven.surefire.debug` / `-Dmaven.failsafe.debug` per seguirli con il debugger sulla porta 5005.

---

## Fase 2 – Esperimenti sulle demo

Lavora in una copia della demo (es. un nuovo package `it.cnr.iasi.saks.esperimenti.eXX`), così la demo originale resta sempre funzionante. Il package **non** deve iniziare con `it.cnr.iasi.saks.groucho`, perché quei pacchetti non vengono instrumentati.

### E1. Governance manager condizionale
- **Obiettivo:** decidere *quando* il test in-vivo viene eseguito.
- **Da leggere:** `AbstractGovernanceManager.checkActivation`, `invivoDemo/DemoGovernanceManager`, `TestGovernanceManager_ActivationWithProbability`.
- **Passi:**
  1. Crea `ManagerCondizionale extends SimpleGovernanceManager` che restituisce `true` solo se il parametro `delta` (da `context.getOtherReferencesInContext().get(0)`) è maggiore di 3.
  2. Registralo:
     - versione annotata: `PropertyUtilNoSingleton.getInstance().setProperty(PropertyUtil.GOVERNANCE_MANAGER_CLASS_LABEL, "...")` nel `main`;
     - versione JSON: `groucho.governance.manager.class=...` nel file `.properties`.
  3. Nel `main` chiama il metodo con `delta` = 1, 5, 2, 10.
- **Cosa osservare:** le righe `... activated` / `... skipped` nel log, il numero di esiti stampati.
- **Domande:** il manager viene letto una volta sola o a ogni chiamata? Cosa succede se il nome della classe è sbagliato? (Guarda `GovernanceManagerFactory`.)

### E2. Attivazione probabilistica e overhead
- **Obiettivo:** riprodurre in piccolo l'idea di `performanceOverheadTest`.
- **Da leggere:** `PerformanceOverheadTest_IT`, `TestGovernanceManager_ActivationWithProbability`.
- **Passi:**
  1. Usa `TestGovernanceManager_ActivationWithProbability` come manager.
  2. Chiama il metodo 1000 volte e misura il tempo totale con `System.nanoTime()`, con probabilità 0, 0.1, 0.5 e 1 (`setActivationProbability`).
  3. Confronta con un'esecuzione senza agent (lancia la stessa classe con una JRE normale).
- **Cosa osservare:** il tempo totale al variare della probabilità; quanto costa la sola instrumentazione con probabilità 0.
- **Domande:** quanto overhead introduce GROUCHO quando non esegue test? E quando ne esegue?

### E3. Carving dello stato
- **Obiettivo:** capire cosa vede GROUCHO dell'oggetto testato.
- **Da leggere:** `SmarterGovernanceManager`, `StateCarver`, `carvingStateTests/SimpleCarvingStateTest`, `DummyClass`.
- **Passi:**
  1. Crea un manager che estende `SmarterGovernanceManager` e stampa `getCarvedState()`.
  2. Aggiungi a `Contatore` un campo `String`, una `List<Integer>`, un oggetto annidato con a sua volta un campo oggetto, un enum.
  3. Prova `carvingDepth` diversi (attenzione: vedi E7).
- **Cosa osservare:** il formato dello stato estratto, fino a che profondità scende, come vengono rappresentati liste ed enum.
- **Domande:** lo stato estratto è sufficiente per distinguere due esecuzioni "diverse" dello stesso oggetto? (Ti servirà per capire `lsh-invivo`.)

### E4. Limiti di checkpoint e rollback
- **Obiettivo:** capire cosa viene ripristinato dopo il test e cosa no. È il punto chiave per l'isolamento.
- **Da leggere:** `RuntimeEnvironmentShield`, `AbstractGovernanceManager.runInvivoTestingSession`.
- **Passi:** nel test in-vivo modifica, uno alla volta:
  1. un campo dell'oggetto testato (già fatto nella demo: viene ripristinato);
  2. un oggetto passato come parametro al metodo (es. aggiungi un parametro `List<Integer>` a `incrementa`);
  3. un campo `static` di `Contatore`;
  4. un oggetto raggiungibile solo indirettamente (campo di un campo);
  5. un oggetto esterno, non collegato al contesto (es. un singleton);
  6. una risorsa fuori dalla heap: un file o `System.setProperty`.

  Dopo la sessione, nel `main` stampa lo stato di ognuno.
- **Cosa osservare:** quali modifiche sopravvivono al rollback.
- ⚠️ *Da verificare:* dal codice, il checkpoint riguarda l'oggetto strumentato e i parametri del metodo. Static, oggetti esterni e risorse esterne non dovrebbero essere ripristinati.
- **Domande:** quali effetti collaterali di un test in-vivo possono "uscire" verso l'applicazione reale?

### E5. Sessioni annidate
- **Obiettivo:** capire cosa succede se il test chiama un metodo annotato.
- **Passi:** nel test in-vivo chiama il metodo annotato invece di `aggiungi`.
- **Cosa osservare:** se parte una seconda sessione, se va in stallo, cosa stampa il log (`Checking for Activation ...`).
- ⚠️ *Da verificare:* `checkActivation` richiede che la sessione sia `INACTIVE` e il lock viene preso con `tryLock`, quindi la chiamata annidata dovrebbe essere saltata.

### E6. Concorrenza: più thread sullo stesso oggetto
- **Obiettivo:** capire come GROUCHO gestisce i thread durante una sessione.
- **Da leggere:** `threadSignalTests/*`, `callback/ThreadHarness.java`, `AbstractGovernanceManager` (`enableEnactmentInvivoTestingSession`, `pauseMe`, `waitOtherThreadsPaused`, `notifyOtherThreads`).
- **Passi:**
  1. Nel `main` crea N thread (2, 5, 20) che chiamano il metodo annotato sullo stesso `Contatore`, con `delta` diversi.
  2. Ripeti con un `Contatore` per thread.
  3. Aggiungi una `Thread.sleep` nel test in-vivo, per allungare la sessione.
- **Cosa osservare:**
  - quante sessioni partono rispetto alle chiamate (`... activated`);
  - le righe `Waiting: X, InvivoReq: Y, Threads: Z`;
  - il valore finale del counter, che deve essere la somma dei soli `delta` reali;
  - eventuali stalli: il ciclo di attesa ha un timeout di 10 secondi (`INTERNAL_LOCK_WAIT_MAX`).
- ⚠️ *Da verificare:* le chiamate concorrenti **saltano** il test invece di accodarsi (`tryLock`).
- **Domande:** il rollback può annullare modifiche fatte da *altri* thread nello stesso intervallo? Quando un thread viene messo in pausa (solo alla creazione di nuovi oggetti)?

### E7. `pauseOtherThreads` e `carvingDepth`
- **Obiettivo:** verificare se gli attributi opzionali dell'annotazione hanno effetto.
- **Passi:**
  1. Ripeti E6 con `@TestableInVivo(..., pauseOtherThreads = false)` e confronta i log.
  2. Ripeti E3 con `carvingDepth = 1, 2, 3`.
  3. Nella versione JSON, cambia gli stessi campi in `model.json`.
- ⚠️ *Da verificare:* dal codice sembra che entrambi siano ignorati. `CrochetMethodVisitor` legge solo `invivoTestClass` e `invivoTest`, e crea il `Context` con i default `pauseOtherThreads = true` e profondità 1. Anche l'agent di `groucho-lab` copia solo quei due campi. Se lo confermi, è un'osservazione da riportare nella tesi.

### E8. Varianti della configurazione JSON
- **Obiettivo:** conoscere i limiti dell'annotazione via JSON.
- **Da leggere:** `groucho-lab/.../config/InstrumentModelStore.java`, `InvivoTestAnnotatorMethodVisitor.java`.
- **Passi:**
  1. Aggiungi a `Contatore` due metodi con lo stesso nome ma parametri diversi (overload) e indica quel nome nel JSON.
  2. Indica nel JSON un metodo che è già annotato nel sorgente, con un test diverso.
  3. Indica una classe in un pacchetto escluso (`groucho.transformer.disable.classesList`).
  4. Metti un nome di metodo sbagliato, poi un nome di file JSON sbagliato.
- **Cosa osservare:** le righe `Annotating as ...`, il valore `annotato dal JSON` stampato dal `main`, eventuali eccezioni.
- **Atteso (dal codice):**
  - gli overload vengono annotati tutti, perché il confronto è solo per nome;
  - l'annotazione già presente nel sorgente vince;
  - un file JSON mancante produce un `FileNotFoundException`. Il JSON viene cercato **nel classpath**.

### E9. Il test in-vivo che fallisce
- **Obiettivo:** capire come viene trattato un test che fallisce o lancia eccezioni.
- **Passi:** nel test in-vivo lancia un'eccezione, poi fai un `assert` falso, poi un ciclo lungo.
- **Cosa osservare:** se l'applicazione prosegue, se il rollback avviene comunque, cosa resta nel log.
- **Atteso (dal codice):** `SimpleGovernanceManager` cattura e stampa le eccezioni e il chiamante non se ne accorge. Verifica se il rollback avviene anche in caso di eccezione: `applyRollbackOnContext` non è in un `finally`.

---

## Fase 3 – I casi del README in `groucho-lab`

Tutti gli esperimenti sono profili di `groucho-lab/pom.xml` e girano con failsafe sulla JRE di CROCHET, con la catena di agent CROCHET → `groucho-lab` (JSON) → `groucho-core`. Tutte le configurazioni usano il manager `TestGovernanceManager_ActivationWithProbability`.

Prima di iniziare:
```bash
cd ~/tesi/groucho && mvn install -DskipTests     # tutti i moduli aggiornati in ~/.m2
cd groucho-lab
```
⚠️ Nessuno di questi profili è stato ancora eseguito in questo ambiente. Alla prima esecuzione annota tempi ed eventuali errori.

### R1. Apache JCS – test originali in-vivo
- **README:** "Apache JCS: Launch the experiment with the original test cases from Apache JCS".
- **Comando:** `mvn -PjcsExperimentsProfile clean verify`
- **Struttura del profilo:**
  - esecuzione `preliminar`: `experiments/jcs/SimpleJCSTest_IT` con `testingConfPreExperiments.properties` → `modelResourcePreExperiments.json` (`LRUMemoryCache.update` → `LRUMemoryCachePrinterInvivoTestClass`, che stampa lo stato);
  - esecuzione `actual`: `experiments/jcs/ShrinkerThreadJCSTest_IT` con `testingConfExperiments.properties` → `modelResourceExperiments.json` (`LRUMemoryCache.update` → `ShrinkerThreadInvivoTestClass.invivoTestMethod`).
- **Da leggere:** `experiments/jcs/*_IT.java`, `experiments/jcs/test/ShrinkerThreadInvivoTestClass.java`, i test JCS originali in `org/apache/jcs/...` (`ShrinkerThreadUnitTest`, `LRUMemoryCacheConcurrentUnitTest`).
- **Cosa osservare:** come un test unitario originale di JCS è stato trasformato in test in-vivo (cosa prende dal `Context` invece di creare un nuovo oggetto), quante sessioni partono, i report in `target/failsafe-reports`.

### R2. OpenSymphony OSCache – test configurabile in-vivo
- **README:** "OpenSymphony OSCache: Launch the experiment with a configurable unit test".
- **Comando:** `mvn -PosCacheExperimentsProfile clean verify`
- **Struttura del profilo:**
  - `preliminar`: `experiments/oscache/SimpleOSCacheTest_IT` (`CacheFilter.doFilter` → `OSCachePrinterInvivoTestClass`);
  - `actual`: `experiments/oscache/LRUCacheOSCacheTest_IT` (`MyDummyLRUCache.size` → `LRUCacheInvivoTestClass.invivoTestMethod`).
- **Da leggere:** il test originale USI `ch/usi/precrime/lrucache/LRUCacheTest.java`, la sua versione configurabile `experiments/oscache/test/ConfigurableLRUCacheUnitTest.java`, `LRUCacheInvivoTestClass`, `it/cnr/iasi/saks/foo/MyDummyLRUCache.java`.
- **Esercizio:** confronta riga per riga `LRUCacheTest` (test offline) con `LRUCacheInvivoTestClass` (test online). Quali assunzioni del test offline non valgono più quando l'oggetto è "vivo"?

### R3. OSCache – generazione di test con EvoSuite (opzionale, lungo)
- **README:** "Generate new tests by means of Evosuite".
- **Prima:** fai un backup di `groucho-lab/src/extra/java`.
- **Configurazione:** profilo `generateTestStubsProfile` (EvoSuite 3.2.2, `cuts` = `com.opensymphony.oscache.base.algorithm.LRUCache`, criterio `METHOD:OUTPUT:CBRANCH`, **60 minuti per classe**).
- **Comandi:**
  ```bash
  mvn -PgenerateTestStubsProfile evosuite:generate
  mvn -PgenerateTestStubsProfile evosuite:export
  ```
- **Output:** `groucho-lab/src/extra/test`. Non aggiungerla al repository.
- **Esercizio:** prendi un test generato e convertilo a mano in test in-vivo: niente `new` della classe sotto test, oggetto preso da `Context.getInstrumentedObject()`. Poi copialo in `src/test/java` e aggiungi la voce nel JSON.
- Per una prima prova riduci `timeInMinutesPerClass` nel pom (es. 2).

### R4. Esperimento di copertura (JCS + OSCache)
- **README:** "Coverage Experiment on both Apache JCS and OpenSymphony OSCache".
- **Comando:** `mvn -PjacocoCoverageExperimentProfile verify`
- **Cosa fa:** esegue gli stessi test in modo tradizionale (surefire, esecuzione `surefire-no-invivo`) e in-vivo (failsafe, `failsafe-invivo`), con JaCoCo sulle classi `AbstractConcurrentReadCache`, `LRUCache`, `LRUMemoryCache`, `ShrinkerThread`. Usa i fat-jar strumentati offline in `src/test/resources/lib/fat-jars/` (leggi `info.txt`).
- **Output:** `target/jacoco.exec` (tradizionale) e `target/jacoco-it.exec` (in-vivo). Il report non viene generato da Maven: va prodotto offline con JaCoCo CLI (0.8.5), puntando ai sorgenti di `jcs` e `oscache`.
- **Domanda chiave per la tesi:** i test in-vivo coprono parti di codice che i test tradizionali non raggiungono, grazie agli stati "reali" degli oggetti?

### R5. Fastjson – test originali in-house
- **README:** "How to launch the Fastjson experiment – 1) Running the tests In-House".
- **Passi:**
  1. Scegli la versione di Fastjson in `groucho-lab/pom.xml` (ora `1.2.78`).
  2. `mvn package`
  3. Configura `src/test/resources/scripts/runTestsInLab.sh`: imposta `VERSION` e `TEST` (la classe di test da `experiments/fastjson/originalTest/...`).
  4. Lancialo dalla cartella `groucho-lab`.
- **Attenzione:** lo script esegue il test **10000 volte**. Per una prima prova riduci il ciclo (es. `{1..10}`), oppure esegui una volta sola con `mvn test -Dtest=<NomeClasse>`.
- **Output:** `OriginalTestInLab-<VERSION>.txt`. Conta quante esecuzioni falliscono: è una misura della **flakiness** del test.

### R6. Fastjson – test in-vivo (benchmark)
- **README:** "2) Running the tests In-Vivo".
- **Passi:**
  1. Versione di Fastjson nel pom (come R5), poi `mvn package`.
  2. In `experiments/fastjson/BenchmarkDriver_IT.java` scegli il file media in ingresso (ora `media.1.json`, in `src/test/resources/input`).
  3. In `src/test/resources/modelResourceFlakinessExperiments.json` scegli `invivoTestClass` e `invivoTest`. Ora è `MyGenericSerializer.deserialize` → `FastjsonInvivoTestClassV1278.invivoIssue3082`. Le classi per versione sono in `experiments/fastjson/test/V12xx`.
  4. `mvn verify -PbenchmarkProfile`
- **Esercizio:** confronta la flakiness in-house (R5) con quella in-vivo dello stesso test sulla stessa versione. È il cuore dell'esperimento Fastjson.

---

## Fase 4 – Uso avanzato: LSH

### A1. `lsh-invivo`
- **Obiettivo:** capire il manager che attiva il test solo per stati "nuovi", usando il locality-sensitive hashing (LSH) in Python via JEP.
- **Da leggere:** `lsh-invivo/README.md`, `LSHInvivoJep.java`, `py/lshinvivo.py`, i test `SimpleLSHInvivoJepTest`, `LSHInvivoResilienceTest`, `LSHInvivoJepWorkerBasicParallelTest`.
- **Passi:**
  1. `mvn surefire:test -pl lsh-invivo -Dtest=SimpleLSHInvivoJepTest`
  2. Studia `isStateUnknown` / `markState`: passa stringhe di stato simili e diverse e guarda quando uno stato viene considerato "nuovo".
- **Note:**
  - L'interprete JEP è legato al thread che lo crea: per questo i test girano in JVM separate (`reuseForks=false`).
  - Lo stato persiste nei file `bucket.data` e `count.data` nella cartella corrente.

### A2. `groucho-lsh-rest`
- **Obiettivo:** lo stesso osservatore di stati esposto come servizio REST.
- **Da leggere:** i test `SimpleLSHRestAPITest_IT`, `SimpleRestAPITest_IT`, `StateObserverRestClientFactory`.
- **Esercizio finale:** collega E3 (carving dello stato) e A1. Scrivi un governance manager per la tua demo che estrae lo stato del `Contatore` e attiva il test solo se l'osservatore LSH lo considera nuovo.

---

## Riepilogo dei comandi
| Scopo | Comando |
|---|---|
| Build completa | `mvn clean install` |
| Build di un modulo senza test | `mvn install -pl <modulo> -DskipTests` |
| Demo annotata | `groucho-core/invivo-demo.sh [debug]` |
| Demo JSON | `groucho-lab/invivo-demo-json.sh [debug]` |
| Un unit test, con debugger | `mvn surefire:test -pl <modulo> -Dtest=<Classe> -Dmaven.surefire.debug` |
| Un integration test, con debugger | `mvn failsafe:integration-test -pl <modulo> -Dit.test=<Classe> -Dmaven.failsafe.debug` |
| JCS | `mvn -PjcsExperimentsProfile clean verify` (in `groucho-lab`) |
| OSCache | `mvn -PosCacheExperimentsProfile clean verify` |
| Copertura | `mvn -PjacocoCoverageExperimentProfile verify` |
| Fastjson in-vivo | `mvn verify -PbenchmarkProfile` |

## Problemi già incontrati
- **Il debugger si collega e poi si scollega subito:** controlla di aver scritto `debug` senza punto e che *Use module classpath* sia `<whole project>`.
- **Il test in-vivo non parte nella versione JSON:** `methodName` nel JSON deve essere il metodo della classe testata, `invivoTest` il metodo della classe di test. Dopo ogni modifica al JSON rifai la build: viene letto da `target/test-classes`.
- **Nessuna instrumentazione:** il package della classe non deve iniziare con `it.cnr.iasi.saks.groucho`, né essere elencato in `groucho.transformer.disable.classesList`.
- **Errori strani in build:** controlla di usare Java 8.
- **Lentezza generale:** la VM VirtualBox e WSL2 si contendono RAM e CPU. Chiudi la VM quando lavori su GROUCHO.
