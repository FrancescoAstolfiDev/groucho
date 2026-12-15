 # Guida all'Analisi del Codice — GROUCHO

> Guida di onboarding per chi analizza questo progetto per la prima volta.
> Segui i moduli **in ordine**: ogni modulo assume che tu abbia già letto
> quelli precedenti e apre solo i file necessari a quello step. Non
> anticipare: se un file non è ancora elencato, non ti serve ancora.

Convenzioni:
- I percorsi `core/…` stanno per `groucho-core/src/main/java/it/cnr/iasi/saks/groucho/…`.
- I percorsi `lab/…` stanno per `groucho-lab/src/main/java/it/cnr/iasi/saks/groucho/lab/instrument/…`.
- I percorsi `lsh/…` stanno per `lsh-invivo/src/main/java/it/cnr/iasi/saks/groucho/lsh/…`.
- I numeri di riga si riferiscono al commit `f650976`.
- Per mettere in pratica ogni modulo, il file `SPERIMENTAZIONI.md` contiene gli esperimenti corrispondenti. Sono indicati alla fine di ogni modulo.

---

## 0. Prima di iniziare — stato reale del progetto

GROUCHO è un prototipo di ricerca (CNR-IASI) funzionante: build e test passano su Java 8, e le demo `Contatore` girano sia nella versione annotata sia in quella JSON. Il codice però mostra la sua natura sperimentale:
- alcuni attributi sono dichiarati ma ignorati;
- alcune classi sono stub o residui di sviluppo;
- un pezzo che il README lascia intendere, cioè la decisione basata su LSH dentro la sessione in-vivo, **non è collegato** al nucleo.

Sapere questo prima evita di cercare comportamenti che non esistono.

| Componente | Stato | Dove |
|---|---|---|
| Annotazione `@TestableInVivo` e iniezione della chiamata | **Implementato** | `core/annotation/TestableInVivo.java`, `core/instrument/CrochetMethodVisitor.java` |
| Attributi `carvingDepth`, `pauseOtherThreads` dell'annotazione | **Parziale**: dichiarati, ignorati dal codice iniettato (che usa sempre i default del `Context`) | `CrochetMethodVisitor.java:95-127, 244-254` |
| Governance manager base e factory | **Implementato** | `core/callback/AbstractGovernanceManager.java`, `SimpleGovernanceManager.java`, `GovernanceManagerFactory.java` |
| `SmarterGovernanceManager` | **Parziale**: estrae lo stato ma attiva sempre (`return true`) | `core/callback/SmarterGovernanceManager.java` |
| Pausa degli altri thread (thread harness) | **Implementato**, con limiti: un thread si ferma solo quando costruisce un oggetto | `core/callback/ThreadHarness.java`, `core/instrument/ThreadHarness*.java` |
| Checkpoint e rollback | **Implementato**, delegato a CROCHET (progetto esterno, scaricato e compilato in build) | `core/isolation/RuntimeEnvironmentShield.java`, `groucho-crochet/pom.xml` |
| Estrazione dello stato (carving) | **Implementato** | `core/common/StateCarver.java` |
| Annotazione da JSON (`groucho-lab`) | **Implementato**, copia solo `invivoTestClass` e `invivoTest` | `lab/*` |
| Osservatore di stati LSH (Python via JEP) | **Implementato** | `lsh/jep/LSHInvivoJep.java`, `lsh-invivo/py/lshinvivo.py` |
| Integrazione LSH ↔ governance manager | **Assente**: nessun manager usa `StateObserver` | — |
| Servizio REST dell'osservatore e relativo client | **Implementato** (codice generato da Swagger); la proprietà `groucho.lsh.rest_client.urlBasePath` non viene letta | `groucho-lsh-rest/…/lsh/rest/api`, `…/rest_client` |
| `LSHInvivoJepDriver` | **Stub** (`isStateUnknown` restituisce sempre `false`) | `lsh/jep/threads/LSHInvivoJepDriver.java` |
| `lsh/jython/Foo.java`, `lsh-invivo/py/foo.py`, `lsh/jep/FooJep.java` | **Vuoto / esempio** | — |
| `core/instrument/Instrumenter.java`, `PrintMessageMethodVisitor.java` | **Residui di sviluppo**, non usati dal flusso | — |
| `groucho-sonar` | **Vuoto**: nessun sorgente, solo modulo aggregatore per la copertura (JaCoCo/Sonar) | `groucho-sonar/pom.xml` |
| `groucho-crochet` | **Vuoto**: nessun sorgente, il pom clona e compila CROCHET | `groucho-crochet/pom.xml` |

---

## 1. Introduzione & Mappa del Dominio

**Cosa fa il sistema.** GROUCHO è un framework di **in-vivo testing** per Java. Invece di eseguire i test in un ambiente separato e con oggetti costruiti apposta, li esegue *dentro l'applicazione in produzione*, nel momento in cui un metodo "interessante" viene invocato, usando lo stato reale degli oggetti. Per non alterare l'applicazione:
- prima del test fa un **checkpoint** degli oggetti coinvolti;
- dopo il test fa un **rollback**.

Il tutto è aggiunto senza modificare il codice sorgente dell'applicazione, riscrivendo il bytecode al caricamento delle classi.

**Quali problemi risolve.**
1. *Instrumentazione trasparente*: aggiungere comportamento a classi esistenti senza ricompilarle. Si usano agent Java e la riscrittura del bytecode con ASM.
2. *Isolamento*: il test opera su oggetti vivi senza che l'applicazione ne veda gli effetti collaterali. Si usa checkpoint/rollback a livello di heap con CROCHET.
3. *Coordinamento concorrente*: durante il test gli altri thread non devono osservare uno stato "sporco". Si usano lock, monitor e pausa dei thread.
4. *(Estensione)* Decidere **quando** valga la pena testare: per esempio solo su stati mai visti, tramite estrazione dello stato e LSH.

**Panoramica dei componenti (solo concetti).**
- **Metodo testabile**: un metodo marcato con `@TestableInVivo`, nel sorgente oppure tramite JSON. Indica quale classe e quale metodo di test eseguire.
- **Test in-vivo**: un metodo `public void nome(Context c)` di una classe con costruttore senza argomenti.
- **Context**: il "fascicolo" passato al test: l'oggetto vivo, i parametri della chiamata, i nomi di classe e metodo.
- **Agent / transformer**: codice che la JVM esegue a ogni caricamento di classe e che può restituire un bytecode modificato.
- **Governance manager**: l'arbitro della sessione. Decide se attivare il test, coordina i thread, chiama checkpoint → test → rollback.
- **Sessione in-vivo**: macchina a stati `INACTIVE → ACTIVATING → ACTIVE → INACTIVE`, una sola alla volta in tutta la JVM.
- **Shield / CROCHET**: il meccanismo di checkpoint e rollback versionato degli oggetti.
- **State carver**: trasforma lo stato di un oggetto in una stringa confrontabile.
- **State observer (LSH)**: servizio esterno al nucleo che dice se uno stato (stringa) è "nuovo" rispetto a quelli già visti.

---

## 2. Percorso di Lettura del Codice

### Modulo 1 — Il contratto: annotazione, Context e configurazione

**Obiettivo del modulo.** Capire *cosa* dichiara chi usa GROUCHO, *cosa* riceve un test in-vivo e *come* il sistema legge la propria configurazione, prima di vedere qualsiasi meccanismo interno.

**File coinvolti (solo questi):**
- `core/annotation/TestableInVivo.java` — righe 25-33: target, retention e i quattro attributi con i default.
- `core/common/Context.java` — campi alle righe 25-34; i quattro costruttori alle righe 36-58: nota quale default viene usato per `pauseOtherThreads`.
- `core/common/InVivoTestingSessionStates.java` e `core/common/InVivoTestingSession.java` — l'enum e `goNextConfiguration()` (righe 44-59).
- `core/config/PropertyUtil.java` — etichette delle proprietà (righe 27-31), costruttore (righe 43-57), `getClassesToExcludeDuringTransformation()` (riga 74).
- `groucho-core/src/test/java/it/cnr/iasi/saks/invivoDemo/Contatore.java` e `ContatoreInvivoTest.java` — un esempio d'uso completo.

**Concetti chiave di Java.**
- *Annotazioni e `RetentionPolicy.RUNTIME`*: un'annotazione è un metadato, che di per sé non esegue nulla. `RUNTIME` la conserva nel `.class`, così un agent (o la reflection) la può leggere. Tutto GROUCHO si basa su questo: l'annotazione è il "segnaposto" che l'agent cerca nel bytecode.
- *Context come oggetto di trasferimento (DTO)*: aggrega i dati che il framework passa al codice dell'utente. La lista `otherReferencesInContext` contiene i parametri attuali della chiamata, già convertiti in oggetti (`int` → `Integer`).
- *Singleton lazy*: `PropertyUtil.getInstance()` crea l'istanza al primo uso e legge **una sola volta** il file indicato dalla proprietà di sistema `groucho.config.file.location`. Il file viene letto dal **filesystem** (`FileInputStream`). È un trade-off tipico: semplice e veloce, ma la configurazione non cambia più durante l'esecuzione e i test devono "barare" con una sottoclasse (`PropertyUtilNoSingleton`, nei sorgenti di test).
- *Macchina a stati esplicita*: `InVivoTestingSession` modella il ciclo di vita della sessione con un enum e una transizione `switch`, invece di flag booleani sparsi.

**Guida passo-passo alla lettura.**
1. Leggi `TestableInVivo`. Annota i default: `carvingDepth = 1`, `pauseOtherThreads = false`.
2. Leggi i costruttori di `Context`. Il costruttore a 5 argomenti delega usando `pauseOtherThreads = true`. Tieni a mente questa incongruenza: tornerà nel Modulo 2.
3. Leggi `InVivoTestingSession.goNextConfiguration()` e disegna su carta il ciclo degli stati.
4. In `PropertyUtil` individua le cinque proprietà supportate. Nota che l'elenco di esclusione viene convertito da `a.b.c` a `a/b/c/`: è il formato dei nomi interni della JVM, che rivedrai nel Modulo 2.
5. Chiudi con la demo: in `Contatore` il metodo annotato delega a un metodo non annotato (`aggiungi`), e `ContatoreInvivoTest` chiama quello. Chiediti perché, la risposta arriva nel Modulo 3.

*Esperimenti collegati: nessuno, il modulo è di sola lettura. Esegui però una volta `groucho-core/invivo-demo.sh` per vedere il contratto all'opera.*

---

### Modulo 2 — Instrumentazione del bytecode: dall'annotazione alla chiamata

**Obiettivo del modulo.** Capire come un agent Java intercetta il caricamento delle classi e come ASM inserisce, all'inizio di ogni metodo annotato, la chiamata al framework. Alla fine saprai spiegare perché i metodi `static` e i costruttori non possono essere annotati. Saprai anche perché la variante JSON funziona solo se il suo agent viene caricato prima.

**File coinvolti (solo questi):**
- `core/instrument/Premain.java` — `premain()` (riga 31): l'entry point dell'agent.
- `core/instrument/AbstractClassTranformer.java` — `isLocallyIgnored()` (righe 32-51) e `isClassNameIgnoredByCrochet()` (righe 53-57).
- `core/instrument/GrouchoClassTransformer.java` — `transform()` (righe 39-62).
- `core/instrument/GrouchoClassVisitor.java` — `visit()` (righe 63-71) e `visitMethod()` (righe 74-97). Per ora salta i rami `ThreadHarness*`: sono del Modulo 3.
- `core/instrument/TestableInVivoAnnotationVisitor.java` — come vengono raccolti i valori dell'annotazione.
- `core/instrument/CrochetMethodVisitor.java` — `visitAnnotation` (62), `visitCode` (77), `applyInstrumentation` (105-127), `injectActualParametersInTheContext` (129-193), `invokeCallback` (244-254).
- *Variante JSON (ultima parte del modulo):* `lab/Premain.java`, `lab/InvivoTestAnnotatorClassTransformer.java`, `lab/InvivoTestAnnotatorMethodVisitor.java` (`visitCode` 77, `applyInstrumentation` 106, `isMethodSubjectToInvivo` 126), `lab/config/InstrumentModelStore.java` (costruttore 41-52, `retreiveMethodInstrumentable` 80-98).

**Concetti chiave di Java e della JVM.**
- *`java.lang.instrument` e `-javaagent`*: la JVM invoca `premain` prima del `main`. Ogni `ClassFileTransformer` registrato riceve i byte di ogni classe caricata e può restituirne una versione modificata (`null` = nessuna modifica). Con più agent, i transformer vengono chiamati **nell'ordine di registrazione**, cioè nell'ordine dei `-javaagent` sulla riga di comando.
- *Nomi interni*: nel bytecode le classi si chiamano `it/cnr/iasi/...`, con le barre. Per questo le esclusioni usano `startsWith("java/")`.
- *Pattern Visitor + catena di decoratori (ASM)*: `ClassReader` "visita" la classe e chiama `visitMethod`, `visitCode`, ecc. su un `ClassVisitor`. Ogni visitor può aggiungere istruzioni e poi delegare al successivo, fino al `ClassWriter` che produce i byte. `GrouchoClassVisitor.visitMethod` costruisce proprio una catena: `CrochetMethodVisitor(ThreadHarness…MethodVisitor(mv))`.
- *Variabili locali e slot*: in un metodo d'istanza lo slot 0 contiene `this` e i parametri seguono dallo slot 1. `long` e `double` occupano due slot. `CrochetMethodVisitor` assume esattamente questo layout (`ALOAD 0` alla riga 118, `slotIndex = 1` alla riga 133). Su un metodo `static` lo slot 0 è il primo parametro, e il layout salta.
- *Boxing manuale*: per mettere i parametri in una `List<Object>` il codice iniettato chiama `Integer.valueOf`, `Long.valueOf`, ecc. È lo `switch` sui tipi alle righe 137-189.
- *Bootclasspath e classloader*: il jar di `groucho-core` viene aggiunto con `-Xbootclasspath/p`, quindi le sue classi sono caricate dal *bootstrap loader*. Così il codice iniettato in *qualsiasi* classe può chiamare `CrochetMethodVisitor.invokeCallback`. Il prezzo: da lì GROUCHO non "vede" le classi dell'applicazione, e deve cercarle esplicitamente con `ClassLoader.getSystemClassLoader()` (lo vedrai nel Modulo 3).

**Guida passo-passo alla lettura.**
1. `Premain.premain`: registra un solo transformer. Nient'altro succede all'avvio.
2. `AbstractClassTranformer.isLocallyIgnored`: elenca i pacchetti esclusi e capisci perché `it/cnr/iasi/saks/groucho/` deve esserci. Instrumentare il framework stesso causerebbe ricorsione.
3. `GrouchoClassTransformer.transform`: leggi lo schema Reader → Visitor → Writer e nota `COMPUTE_MAXS`. ASM ricalcola la dimensione dello stack, necessaria perché si aggiungono istruzioni.
4. `GrouchoClassVisitor.visitMethod`: osserva che **ogni** metodo passa per un `CrochetMethodVisitor`. È quest'ultimo a decidere se agire.
5. `CrochetMethodVisitor.visitAnnotation`: confronta il descrittore `Lit/cnr/.../TestableInVivo;`. Solo se coincide attiva l'`AnnotationVisitor`, che raccoglie i valori come stringhe. Nota che vengono letti solo `invivoTestClass` e `invivoTest` (riga 95).
6. `visitCode`: l'iniezione avviene **all'inizio** del corpo del metodo. Il test vede quindi lo stato *prima* dell'esecuzione reale.
7. `applyInstrumentation` + `injectActualParametersInTheContext`: traduci a mano in Java il bytecode generato. Otterrai circa:
   `List l = new ArrayList(); l.add(Integer.valueOf(delta)); CrochetMethodVisitor.invokeCallback(this, "…", "…", "…", testClass, test, l);`
8. `invokeCallback` (244-254): crea il `Context` con il costruttore a 5 argomenti. Collega questo al punto 2 del Modulo 1: `pauseOtherThreads` vale sempre `true`, `carvingDepth` sempre 1.
9. *Variante JSON.* `InvivoTestAnnotatorMethodVisitor.visitCode` non inietta chiamate, aggiunge un'**annotazione** al metodo se `InstrumentModelStore` lo trova nel JSON. Leggi `retreiveMethodInstrumentable`: il confronto è solo per nome di classe e di metodo, quindi gli overload vengono annotati tutti. Nel costruttore dello store, il JSON viene cercato **nel classpath** (`getResourceAsStream`), a differenza del file di proprietà. Infine deduci l'ordine obbligatorio: l'agent di `groucho-lab` deve trasformare la classe *prima* di quello di `groucho-core`, altrimenti `CrochetMethodVisitor` non trova l'annotazione.

*Esperimenti collegati: E5 (sessioni annidate), E7 (attributi ignorati), E8 (varianti JSON).*

---

### Modulo 3 — Governance e concorrenza: chi decide e chi aspetta

**Obiettivo del modulo.** Capire come la sessione in-vivo viene arbitrata in un programma multi-thread:
- un solo test alla volta in tutta la JVM;
- attivazione decisa da una strategia sostituibile;
- gli altri thread messi in pausa, ma solo in certi punti.

**File coinvolti (solo questi):**
- `core/callback/GovernanceManagerFactory.java` — costruttore (righe 28-43): scelta del manager per nome di classe.
- `core/callback/ThreadHarness.java` — l'interfaccia con i tre "ganci" per i thread.
- `core/instrument/ThreadHarnessCallbackInvoker.java` — i tre metodi statici chiamati dal codice iniettato.
- `core/instrument/ThreadHarnessConstructorsMethodVisitor.java` (`applyInstrumentation`, riga 82) e `ThreadHarnessRunMethodVisitor.java` (`visitCode` 60, `visitInsn` 66-72).
- `core/instrument/GrouchoClassVisitor.java` — torna ora a `visit()` (righe 66 e 70) e ai rami di `visitMethod()` (righe 84-93).
- `core/callback/AbstractGovernanceManager.java` — **tutto**, in particolare `runInvivoTestingSession` (89-133), `enableEnactmentInvivoTestingSession` (51-64), `waitOtherThreadsPaused` (153-168), `pauseMe` (202-216), `notifyOtherThreads` (194-200). Salta `waitOtherThreadsPausedOLD`: è codice morto.
- `core/callback/SimpleGovernanceManager.java` — `doInvivoTestingSession` (righe 36-81). Il metodo `convertSignature` viene chiamato con `null` e non ha effetto.

**Concetti chiave di Java e di concorrenza.**
- *Template Method*: `AbstractGovernanceManager.runInvivoTestingSession` fissa l'algoritmo (lock → attivazione? → pausa → checkpoint → test → rollback → risveglio). Le sottoclassi riempiono solo i due passi astratti `evaluateActivation` e `doInvivoTestingSession`. È il punto di estensione principale di GROUCHO.
- *Factory + reflection*: il manager viene scelto a runtime con `Class.forName(nome).newInstance()`. Se il nome è sbagliato, la factory ripiega silenziosamente su `SimpleGovernanceManager`. Comodo, ma un errore di configurazione passa inosservato.
- *`ReentrantLock.tryLock()`*: prova a prendere il lock **senza aspettare**. Se un'altra sessione è in corso, la richiesta corrente viene **scartata**, non accodata. La rientranza spiega il ciclo alle righe 126-128 (`getHoldCount()`): durante il test lo stesso thread può riprendere il lock (per esempio costruendo oggetti), e alla fine va rilasciato tante volte quante è stato preso.
- *Monitor `synchronized` + `wait/notify`*: due oggetti-lock statici con ruoli distinti. `INTERNAL_LOCK` protegge i contatori e segnala "un thread si è fermato o è terminato". `THREAD_LOCKER` è la "sala d'attesa" dove i thread in pausa dormono fino a `notifyAll`.
- *`volatile` non è atomicità*: i contatori statici sono `volatile`, cioè visibili a tutti i thread. Ma `x++` resta una lettura seguita da una scrittura, ed è corretto solo perché ogni incremento avviene sotto un lock specifico. Verifica quale per ciascun counter: non sono tutti lo stesso.
- *Punti di sospensione cooperativi*: un thread non viene fermato "dall'esterno", come farebbe un debugger. Si ferma da solo quando esegue codice iniettato, cioè all'inizio di un costruttore instrumentato.

**Guida passo-passo alla lettura.**
1. `GovernanceManagerFactory`: segui come la proprietà del Modulo 1 diventa un oggetto. Nota che il manager è unico per JVM (statico).
2. `GrouchoClassVisitor.visit` e `visitMethod`, i rami saltati nel Modulo 2:
   - i **costruttori** vengono instrumentati solo se la superclasse diretta è `Object`;
   - il metodo **`run()`** solo se la classe implementa `Runnable`, anche tramite superclasse.
3. I due `ThreadHarness*MethodVisitor`:
   - all'inizio di ogni costruttore viene iniettato `invokeCallback_checkInTheConstructors`;
   - all'inizio di `run()` viene iniettato `incThread`, e prima di ogni `return` o `throw` esplicito viene iniettato `decThread`.
4. `AbstractGovernanceManager.runInvivoTestingSession` (89-133), riga per riga, tenendo accanto il disegno degli stati del Modulo 1:
   - `tryLock` → se fallisce, l'intero metodo non fa nulla;
   - `checkActivation` = sessione `INACTIVE` **e** `evaluateActivation(context)`;
   - `goNextConfiguration` → `ACTIVATING`, poi l'eventuale attesa degli altri thread, poi `ACTIVE`;
   - shield, test, shield (Modulo 4), risveglio;
   - `finally`: reset dello stato e rilascio del lock.
5. `enableEnactmentInvivoTestingSession` + `pauseMe`: un thread che costruisce un oggetto mentre un altro detiene il lock si mette in `THREAD_LOCKER.wait()`, ma **solo** se la sessione è in `ACTIVATING` e `pauseOtherThreads` è vero.
6. `waitOtherThreadsPaused`: la condizione `PAUSED + IN_SESSIONE >= THREAD_COUNTER` e il `wait(10000)` dentro un `while`. Il timeout non fa uscire dal ciclo, fa solo ricontrollare la condizione.
7. `SimpleGovernanceManager.doInvivoTestingSession`: classe e metodo di test cercati con il **system class loader** (vedi Modulo 2, bootclasspath), istanza creata con `newInstance()`, eccezioni catturate e solo stampate.

*Esperimenti collegati: E1 (manager condizionale), E2 (attivazione probabilistica e overhead), E5, E6 (concorrenza), E9 (test che fallisce).*

---

### Modulo 4 — Isolamento e stato: checkpoint, rollback, carving

**Obiettivo del modulo.** Capire *cosa* viene protetto durante il test e come lo stato di un oggetto viene trasformato in una stringa confrontabile. Sono i due ingredienti che un governance manager "intelligente" usa per decidere.

**File coinvolti (solo questi):**
- `core/isolation/RuntimeEnvironmentShield.java` — `applyCheckpointOnContext` (39-49), `applyRollbackOnContext` (51-62), `performCheckpoint` / `performRollback` (80-109).
- `core/common/StateCarver.java` — costruttore (46-56), `carveAllFields` (67-76), `flattenInteralState` (85-141), `processArrays` (143-165), `isComplexType` / `isSpecialComplexType` (190-202), `checkFieldProcessing` (213-222).
- `core/callback/SmarterGovernanceManager.java` — tutto: è il collegamento fra carving e governance.

CROCHET resta una **scatola nera**: non aprirne i sorgenti in `groucho-crochet/target/crochet`. Ti basta il contratto descritto sotto.

**Concetti chiave.**
- *Checkpoint/rollback versionato (CROCHET)*: CROCHET riscrive le classi, anche quelle del JDK, aggiungendo a ogni oggetto i metodi `$$crijCheckpoint(v)` e `$$crijRollback(v)` e l'interfaccia `CRIJInstrumented`. Un checkpoint con versione `v` "fotografa" l'oggetto e, in modo lazy, ciò che raggiunge. Il rollback alla stessa versione lo ripristina. Per gli oggetti non instrumentati, come gli array, si passa da `ArrayWrapper` e `ObjectWrapper` (il messaggio `Crochet Wrapper needed!!` che vedi nel log della demo).
- *Radici dell'isolamento*: lo shield applica checkpoint e rollback **solo** all'oggetto strumentato e ai parametri della chiamata. Tutto ciò che non è raggiungibile da queste radici (campi `static`, singleton, file, rete) non è protetto. È il principale limite concettuale dell'in-vivo testing basato su heap.
- *Idioma: chiamata statica tramite riferimento nullo*: `CROCHET_AGENT` non viene mai inizializzato, eppure `CROCHET_AGENT.getNewVersionForCheckpoint()` funziona perché il metodo è `static`. In Java, una chiamata statica su un riferimento `null` non lancia `NullPointerException`. È legale ma fuorviante: riconoscilo quando lo incontri.
- *`WeakReference`*: le radici sotto checkpoint vengono ricordate senza impedirne la garbage collection.
- *Reflection e serializzazione "fatta in casa"*: `StateCarver` visita i campi con `getDeclaredFields()`:
  - li ordina per nome, così l'output è deterministico;
  - salta i `final`;
  - forza `setAccessible(true)` sui campi privati;
  - scende ricorsivamente fino a `maxCarvingDepth`.

  È una visita in profondità limitata, senza rilevamento dei cicli: la profondità massima è l'unica protezione contro la ricorsione infinita.

**Guida passo-passo alla lettura.**
1. `RuntimeEnvironmentShield.applyCheckpointOnContext`: identifica le radici (oggetto + parametri) e collega la lista dei parametri al codice iniettato del Modulo 2.
2. `performCheckpoint`: il `try`/`catch (ClassCastException)` distingue gli oggetti instrumentati da CROCHET dagli altri. Nota che è un controllo di tipo fatto *con un'eccezione*.
3. Torna a `AbstractGovernanceManager` righe 112-117: checkpoint, test e rollback sono **sequenziali, senza `finally`**. Chiediti cosa succede se il test lancia un'eccezione non catturata da `SimpleGovernanceManager`.
4. `StateCarver.flattenInteralState`: simula a mano il risultato per un `Contatore` con un campo `int`, poi con un campo `List`. Considera che, dal Modulo 2, la profondità vale sempre 1: i campi oggetto diventano `[]` perché a profondità 0 non si scende più. `String` e `Number` invece vengono stampati con `toString()`.
5. `SmarterGovernanceManager.evaluateActivation`: estrae lo stato e poi restituisce sempre `true`. È il punto in cui un manager reale dovrebbe confrontare lo stato con quelli già visti (Modulo 5).

*Esperimenti collegati: E3 (carving), E4 (limiti del rollback), E9.*

---

### Modulo 5 — Osservatore degli stati: LSH, persistenza, processo Python e servizio REST

**Obiettivo del modulo.** Capire il sottosistema che risponde alla domanda "questo stato l'ho già visto?":
- l'algoritmo (MinHash + LSH);
- dove viene persistito lo stato dell'osservatore;
- come un interprete Python viene usato da Java rispettando i vincoli sui thread;
- come il tutto viene esposto via REST.

Ricorda la tabella della sezione 0: questo sottosistema **non è chiamato** dal nucleo del Modulo 3.

**File coinvolti (solo questi):**
- `lsh/StateObserver.java` e `lsh/StateObserverLSH.java` — le due interfacce (tre operazioni: `isStateUnknown`, `markState`, `resetStateObserver`).
- `lsh-invivo/py/lshinvivo.py` — `_xxh64` e `hash_family` (righe 28-43), `state_minhashing`, `LSH_candidates`, `get_signature` (120-130), `load_data` / `save_data` (135-151), `invivo_gov` (155-166), parametri (172-180), `__main__` (184-203).
- `lsh/jep/LSHInvivoJep.java` — `attachJEP` (80), `escapingUnxepectedChars` (95), `invokeJepInerpreter` (104-143), `extractPythonScripts` (145), `detachJEP` (163), `configurePyArgv` (177).
- `lsh/StateObserverFactory.java` e `lsh/ConcurrentStateObserverFactory.java`.
- `lsh/jep/threads/LSHInvivoJepWorker.java` (`run` 45-140, `requesterSyncronizationLogic` 189-214) e `lsh/jep/threads/ConditionToken.java`.
- `groucho-lsh-rest/src/main/java/it/cnr/iasi/saks/groucho/lsh/service/impl/IsunknownApiServiceImpl.java` e `…/rest/api/impl/IsunknownApiController.java`.
- `groucho-lsh-rest/src/main/java/it/cnr/iasi/saks/groucho/lsh/rest_client/StateObserverRestClientFactory.java` e `StateObserverRestClient.java`.

**Concetti chiave.**
- *MinHash + LSH*: lo stato viene spezzato in *shingle* di `k = 5` caratteri, e ogni shingle viene "riassunto" con `n = 10` funzioni di hash (xxHash con semi diversi). La firma risultante viene divisa in `b = 2` bande di `r = 5` righe. Due stati diventano "candidati simili" se coincidono in almeno una banda, e la soglia approssimata è `(1/b)^(1/r) ≈ 0,87`. È un compromesso fra precisione e costo: niente confronto con tutti gli stati già visti, solo una ricerca in tabelle hash.
- *Persistenza su file (pickle)*: il "bucket" LSH e il counter vengono salvati in `bucket.data` e `count.data` nella **directory corrente**. Questo vale per ogni chiamata, perché lo script viene rieseguito interamente (`runScript`). Il trade-off:
  - massima durabilità e semplicità: lo stato sopravvive ai riavvii;
  - I/O a ogni query, nessun lock fra processi diversi, dipendenza dalla directory di lavoro.

  Il "recovery" è implicito (il prossimo avvio rilegge i file), il "reset" consiste nel cancellarli. `hashes.data` è dichiarato ma non usato.
- *Interprete incorporato (JEP) e affinità di thread*: JEP esegue CPython nello stesso processo della JVM. Un interprete può essere usato **solo dal thread che l'ha creato**. `LSHInvivoJep` lo tiene in un campo `static` protetto da un `synchronized(LOCK)`: questo serializza gli accessi, ma non risolve l'affinità.
- *Thread proprietario + coda di richieste (simile al modello ad attori)*: `LSHInvivoJepWorker` risolve l'affinità con un unico thread che possiede l'interprete. I client mettono un `ConditionToken` in una `ConcurrentLinkedQueue`, segnalano il worker con una `Condition` e aspettano sulla propria `Condition` che il risultato sia pronto. Il flag `resultFetched` chiude il passaggio di consegne, così il worker non sovrascrive il risultato prima che il client l'abbia letto.
- *Costruzione di codice tramite stringhe*: `configurePyArgv` costruisce letteralmente il codice Python `sys.argv = ['…','…']` concatenando stringhe. `escapingUnxepectedChars` sostituisce gli apici, ed è una difesa minima contro l'*injection*, verificata da `LSHInvivoResilienceTest`.
- *REST generato (Swagger + Spring)*: controller e client sono generati da una specifica OpenAPI. La logica sta tutta nei `*ServiceImpl`, che delegano al `ConcurrentStateObserverFactory` (singleton, worker unico). Il servizio risponde su `localhost:8080/groucho-state-observer`.

**Guida passo-passo alla lettura.**
1. Le due interfacce: nota che sono identiche nella firma. Cambia solo il significato atteso della stringa: stato "grezzo" oppure già codificato LSH.
2. `lshinvivo.py`, dal basso verso l'alto:
   - `__main__`: carica, decide, aggiorna, salva;
   - `invivo_gov`: `run_invivo = 0` se esistono candidati simili; in modalità `-q` non registra lo stato;
   - `get_signature`, `state_minhashing`, `LSH_candidates`.
3. `LSHInvivoJep.invokeJepInerpreter`: segui come i parametri Java diventano `sys.argv`, come viene eseguito lo script e come `run_invivo` torna a Java con `getValue`.
4. `StateObserverFactory` vs `ConcurrentStateObserverFactory`: la prima crea un osservatore legato al thread chiamante, la seconda avvia un worker in un thread dedicato. Collega la differenza all'affinità di thread.
5. `LSHInvivoJepWorker`:
   - dal lato client, `requesterSyncronizationLogic`: accoda, segnala, aspetta, legge il risultato;
   - dal lato worker, `run`: ciclo con `awaitNanos(20 s)`, estrazione dalla coda, esecuzione, `setResultReady`, attesa di `resultFetched`.
   - Poi cerca dove viene letto `isResultCorrupted`: in `lsh-invivo` non viene letto da nessuna parte. Che cosa riceve un client se lo script Python fallisce?
6. REST: segui `isStateUnknown` dal controller al service fino al worker. Nel controller, `isStateUnknownLSH` chiama `isStateUnknown`, non la variante `…LSH`. Le due operazioni hanno la stessa implementazione, ma è un'incoerenza da notare.
7. Client: `StateObserverRestClientFactory()` passa `null` come URL invece di leggere `groucho.lsh.rest_client.urlBasePath` (vedi il commento alle righe 29-30). Quindi si usa il default dell'`ApiClient` generato.

*Esperimenti collegati: A1 (`lsh-invivo`), A2 (`groucho-lsh-rest`) e l'esercizio finale, che realizza l'integrazione mancante.*

---

## 3. Checklist di Tracciamento del Flusso (Life of a Request)

### A. Chiamata a un metodo annotato (sessione in-vivo completa)

```
[Avvio JVM] java -javaagent:CRIJ.jar -javaagent:groucho-core.jar ...
│   core/instrument/Premain.premain()  → registra GrouchoClassTransformer
▼
[Caricamento della classe Contatore]
│   GrouchoClassTransformer.transform()
│   ├─ classe esclusa (java/, it/cnr/iasi/saks/groucho/, lista proprietà) → null, nessuna modifica
│   └─ altrimenti ClassReader → GrouchoClassVisitor → ClassWriter
│        visitMethod(): catena CrochetMethodVisitor(ThreadHarness…MethodVisitor(mv))
│        CrochetMethodVisitor.visitAnnotation(): trovata @TestableInVivo
│        CrochetMethodVisitor.visitCode(): inietta all'inizio del metodo
│          new ArrayList → add(parametri boxati) → invokeCallback(this, …, lista)
▼
[Il programma chiama counter.incrementa_annotated(5)]
│   esegue il codice iniettato prima del corpo
│   CrochetMethodVisitor.invokeCallback()  (riga 244)
│     new Context(this, classe, metodo, testClass, test)   ← pauseOtherThreads=true, depth=1
│     GovernanceManagerFactory.getInstance().getGovernanceManager()
▼
[AbstractGovernanceManager.runInvivoTestingSession(ID, context)]  (riga 89)
│   INVIVO_SESSION_LOCK.tryLock()
│   ├─ fallito (un'altra sessione è in corso) → ritorna subito, nessun test
│   └─ ottenuto
│       checkActivation(): sessione INACTIVE && evaluateActivation(context)
│       ├─ false → "... skipped", finally: reset stato + unlock
│       └─ true
│           stato → ACTIVATING
│           pauseOtherThreads? → waitOtherThreadsPaused()   (vedi flusso B)
│           stato → ACTIVE
│           RuntimeEnvironmentShield.applyCheckpointOnContext()   oggetto + parametri
│           doInvivoTestingSession(context)
│             SimpleGovernanceManager: Class.forName(test, systemClassLoader)
│             newInstance() → getMethod(test, Context.class) → invoke
│             ├─ ok → il test modifica lo stato vivo
│             └─ eccezione → catturata e stampata, si prosegue
│           RuntimeEnvironmentShield.applyRollbackOnContext()     stato ripristinato
│           notifyOtherThreads(): THREAD_LOCKER.notifyAll()
│       finally: resetConfiguration() → INACTIVE, unlock × getHoldCount()
▼
[Ritorno nel metodo annotato]
│   esegue il corpo originale: aggiungi(delta) sullo stato ripristinato
▼
[Effetto visibile all'applicazione: solo quello della chiamata reale]
```

### B. Un secondo thread durante la sessione (pausa cooperativa)

```
[Thread T2 avviato: classe Runnable instrumentata]
│   ThreadHarnessRunMethodVisitor: inizio di run() → invokeCallback_incThread()
│   AbstractGovernanceManager.incThreads(): synchronized(INTERNAL_LOCK) THREAD_COUNTER++
▼
[T1 apre una sessione e si trova in ACTIVATING]
│   waitOtherThreadsPaused(): synchronized(INTERNAL_LOCK)
│   while (PAUSED + IN_SESSIONE < THREAD_COUNTER) INTERNAL_LOCK.wait(10 s)
▼
[T2 esegue "new Qualcosa()" (costruttore instrumentato, superclasse Object)]
│   ThreadHarnessConstructorsMethodVisitor → invokeCallback_checkInTheConstructors()
│   enableEnactmentInvivoTestingSession(): INVIVO_SESSION_LOCK.tryLock()
│   ├─ ottenuto (nessuna sessione, oppure T2 è il thread della sessione: lock rientrante) → unlock, prosegue
│   └─ fallito (T1 detiene il lock) → pauseMe()
│        synchronized(INTERNAL_LOCK) notify()            sveglia T1 perché ricontrolli
│        synchronized(THREAD_LOCKER)
│        ├─ sessione ACTIVATING && pauseOtherThreads → PAUSED++ ; THREAD_LOCKER.wait()
│        └─ altrimenti → prosegue senza fermarsi
▼
[T1: condizione soddisfatta → ACTIVE → checkpoint → test → rollback]
│   notifyOtherThreads(): PAUSED = 0 ; THREAD_LOCKER.notifyAll()
▼
[T2 si risveglia e completa il costruttore]
│   ...
│   fine di run() (return/throw espliciti) → invokeCallback_decThread()
│   decThreads(): THREAD_COUNTER-- ; INTERNAL_LOCK.notify()
│   ├─ T2 termina con un'eccezione propagata da un metodo chiamato → decThread NON eseguito
│   └─ T2 non costruisce oggetti (es. dorme o fa I/O) → non si mette mai in pausa
│        in entrambi i casi T1 resta nel while di waitOtherThreadsPaused
```

### C. Annotazione da JSON (variante `groucho-lab`)

```
[Avvio JVM] -javaagent:CRIJ.jar -javaagent:groucho-lab.jar -javaagent:groucho-core.jar
│   -Dgroucho.config.file.location=…/invivoDemoJson.properties   (letto dal filesystem)
▼
[Caricamento di invivoDemoJson.Contatore]
│   1° transformer: lab/InvivoTestAnnotatorClassTransformer.transform()
│     InvivoTestAnnotatorMethodVisitor.visitCode()
│       InstrumentModelStore.getInstance()   (prima volta: legge il JSON dal CLASSPATH)
│       retreiveMethodInstrumentable(classe, metodo)   confronto solo per nome
│       ├─ non trovato, o @TestableInVivo già presente → nessuna modifica
│       └─ trovato → aggiunge @TestableInVivo(invivoTestClass, invivoTest) al metodo
│   2° transformer: GrouchoClassTransformer.transform()
│     vede l'annotazione appena aggiunta → stesso percorso del flusso A
▼
[Da qui in poi il flusso è identico al flusso A]
```

### D. Query all'osservatore LSH via REST

```
[Client] StateObserverRestClient.isStateUnknown(stato)
│   POST http://localhost:8080/groucho-state-observer/…   (URL di default: la proprietà non viene letta)
▼
[Spring] IsunknownApiController.isStateUnknown(body)
│   IsunknownApiServiceImpl.isStateUnknown(body)
│   ConcurrentStateObserverFactory.getInstance()   singleton; al primo uso avvia il worker
▼
[Thread richiedente] LSHInvivoJepWorker.requesterSyncronizationLogic(token)
│   lock → coda.add(token) → workerCondition.signal() → while(!ready) c.await()
▼
[Thread worker]  run(): estrae il token dalla coda
│   LSHInvivoJep.isStateUnknown() → invokeJepInerpreter(query=true)
│     configurePyArgv(): sys.argv = ['…','-q', stato]
│     runScript(lshinvivo.py): load_data() da bucket.data/count.data → invivo_gov() → save_data()
│     getValue("run_invivo")
│   ├─ ok → isStateUnknownLastResult = risultato
│   └─ LSHException → token.setResultCorrupted(e)   (il richiedente non lo controlla)
│   token.setResultReady() → signal → attende resultFetched
▼
[Thread richiedente] legge isStateUnknownLastResult → resultFetched = true → signal → unlock
▼
[HTTP 200 true/false]   oppure 404 se l'eccezione emerge già nella factory
```

---

## 4. Domande di Autoverifica

1. **[Modulo 1 + 2]** L'annotazione dichiara `pauseOtherThreads() default false`, ma il codice iniettato crea il `Context` con `pauseOtherThreads = true`. Quale dei due valori determina davvero il comportamento? Dove modificheresti il codice per rispettare l'annotazione, considerando che i valori dell'annotazione sono disponibili solo durante la trasformazione e non a runtime?
2. **[Modulo 2]** Perché annotare un metodo `static` o un costruttore produce bytecode errato? Indica le righe esatte di `CrochetMethodVisitor` che fanno l'ipotesi violata. Cosa dovrebbe cambiare per supportare i metodi statici?
3. **[Modulo 2 + 3]** Il jar di `groucho-core` è nel bootclasspath. Perché allora `SimpleGovernanceManager` e `GovernanceManagerFactory` usano `ClassLoader.getSystemClassLoader()` invece di `Class.forName(nome)`? Cosa succederebbe con la seconda forma?
4. **[Modulo 3]** Due thread chiamano contemporaneamente un metodo annotato. Quante sessioni in-vivo partono? Il secondo test viene rimandato o perso? Quali conseguenze ha questa scelta per un esperimento che vuole misurare quante volte un test viene eseguito?
5. **[Modulo 3 + 4]** Nel flusso B, un thread conteggiato in `THREAD_COUNTER` sta facendo I/O bloccante e non costruisce oggetti. Cosa succede alla sessione aperta da un altro thread? E se il test in-vivo lancia un'eccezione non controllata che sfugge a `doInvivoTestingSession`: il rollback avviene? Il lock viene rilasciato?
6. **[Modulo 4 + 5]** Con la profondità di carving sempre pari a 1, due `Contatore` che differiscono solo in un campo di tipo `List` producono la stessa stringa? Se sì, quale effetto avrebbe usare quella stringa come input dell'osservatore LSH, in termini di falsi "stato già visto"?
7. **[Modulo 5]** Nel worker JEP, un'eccezione Python viene registrata con `setResultCorrupted` ma il richiedente restituisce `isStateUnknownLastResult`. Che valore riceve il client in caso di errore? Proponi una modifica a `requesterSyncronizationLogic` che propaghi l'errore senza rompere il protocollo `resultFetched`.

---

*Una volta completati tutti i moduli e risposto alle domande della sezione 4, sei pronto a leggere i file di test per verificare la copertura e gli scenari analizzati. I principali sono:*
- *`groucho-core`: `itTests/SimpleContextTest_IT`, `performanceOverheadTest/PerformanceOverheadTest_IT`, `carvingStateTests/SimpleCarvingStateTest`, `threadSignalTests/SimpleThreadTest`, `invivoDemo/ContatoreInvivo_IT`;*
- *`groucho-lab`: `instrument/test/it/SimpleTest_IT`, `instrument/test/json/ModelJSONTest`, gli esperimenti in `instrument/test/experiments/{jcs,oscache,fastjson}`;*
- *`lsh-invivo`: `SimpleLSHInvivoJepTest`, `LSHInvivoResilienceTest`, `threads/LSHInvivoJepWorkerBasicParallelTest`;*
- *`groucho-lsh-rest`: `SimpleLSHRestAPITest_IT`, `SimpleRestAPITest_IT`.*

*Poi passa a `SPERIMENTAZIONI.md` per verificare sul campo le risposte che hai dato.*
