# LSH in GROUCHO

> Analisi del codice di `lsh-invivo` e `groucho-lsh-rest`.
> Le osservazioni marcate *(da verificare)* sono dedotte dalla lettura del codice e non ancora confermate sperimentalmente.

## 0. A cosa serve

L'LSH risponde a una domanda: **"questo stato del programma l'ho già visto, o uno molto simile?"**

- **Sì** → un nuovo test in-vivo aggiungerebbe poco, quindi si può saltare.
- **No** → conviene eseguirlo.

L'obiettivo è spendere l'overhead del test in-vivo solo sugli stati nuovi.

| Modulo | Contenuto |
|---|---|
| `lsh-invivo` | algoritmo (Python) e ponte Java↔Python (JEP) |
| `groucho-lsh-rest` | servizio REST Spring Boot che lo espone, più un client Java |

---

## 1. Architettura a livelli

```
 Chiamante Java (governance manager, test, client REST)
        │  StateObserver: isStateUnknown(s) / markState(s) / resetStateObserver()
        ▼
 ConcurrentStateObserverFactory (singleton)
        │
        ▼
 LSHInvivoJepWorker  ── un thread dedicato, coda di richieste
        │
        ▼
 LSHInvivoJep  ── un SharedInterpreter JEP statico (CPython dentro la JVM)
        │  runScript(lshinvivo.py) con sys.argv impostato
        ▼
 lshinvivo.py  ── shingling → MinHash → banding → bucket.data / count.data
```

L'interfaccia `StateObserver` (`lsh-invivo/src/main/java/it/cnr/iasi/saks/groucho/lsh/StateObserver.java`) ha tre metodi:

| Metodo | Significato | Chiamata a Python |
|---|---|---|
| `isStateUnknown(s)` | interroga senza registrare | `lshinvivo.py -q s` |
| `markState(s)` | registra lo stato (il risultato viene ignorato) | `lshinvivo.py s` |
| `resetStateObserver()` | chiude l'interprete e cancella `bucket.data` e `count.data` | — |

Schema d'uso previsto: **`isStateUnknown` → test in-vivo solo se `true` → `markState`**.

`StateObserverLSH` ha la stessa firma. Era pensata per ricevere uno stato già codificato LSH, ma oggi entrambe le interfacce finiscono nello stesso codice.

---

## 2. L'algoritmo (`lsh-invivo/py/lshinvivo.py`)

Lo stato arriva come **stringa**. Nell'idea originale è quella prodotta dallo `StateCarver` di `groucho-core`.

Parametri (riga 174): `k, n, r, b = 5, 10, 5, 2`.

### 2.1 Shingling, `get_signature` (righe 119-130)

La stringa viene spezzata in tutte le sottostringhe di **k = 5 caratteri** consecutivi:

```
"valore=12" → "valor", "alore", "lore=", "ore=1", "re=12"
```

Ogni shingle viene trasformato in un intero con `xxh64`. Il risultato è un **insieme**, quindi i duplicati spariscono e l'ordine non conta più.

Due stati sono "simili" se i loro insiemi di shingle si sovrappongono molto. La misura è la **similarità di Jaccard**:

```
J(A, B) = |A ∩ B| / |A ∪ B|
```

### 2.2 MinHash, `state_minhashing` (righe 46-64)

Confrontare insiemi interi costa troppo, quindi ogni insieme viene compresso in una **firma di n = 10 valori**:

- ci sono 10 funzioni hash, cioè `xxh64` con seed diversi `37*(2i+1)` (`hash_family`, riga 40);
- per ogni funzione si tiene il **minimo** hash su tutti gli shingle.

Proprietà chiave: `P[minhash_i(A) = minhash_i(B)] = J(A, B)`. La quota di posizioni uguali fra due firme stima quindi la similarità.

### 2.3 Banding LSH, `LSH_candidates` / `add_to_bucket` (righe 70-116)

La firma da 10 valori viene divisa in **b = 2 bande da r = 5 righe**. Ogni banda viene a sua volta hashata e usata come chiave in un dizionario:

```
bucket = { 0: {hash(banda0) -> {id stati}},   # banda righe 0-4
           5: {hash(banda1) -> {id stati}} }  # banda righe 5-9
```

Uno stato è **"già visto"** se **almeno una banda** coincide esattamente con quella di uno stato registrato. In quel caso `len(sim_cand) > 0` e `run_invivo = 0` (`invivo_gov`, righe 155-166).

La probabilità di risultare "già visto" in funzione della similarità `s` è:

```
P(già visto) = 1 − (1 − s^r)^b = 1 − (1 − s⁵)²
```

| similarità s | 0.5 | 0.7 | 0.8 | 0.87 | 0.9 | 0.95 |
|---|---|---|---|---|---|---|
| P("già visto") | 6% | 31% | 55% | ≈67% | 83% | 95% |

La soglia "morbida" indicata nel commento a riga 174, `(1/b)^(1/r) = 0.87`, è il punto in cui la curva sale ripida. Con parametri così piccoli la curva è poco netta: stati simili all'80% vengono trattati come "nuovi" circa una volta su due.

La configurazione commentata a riga 173 (`n=100, r=10, b=10`, soglia ≈ 0.79) sarebbe molto più selettiva, ma anche più lenta.

### 2.4 Persistenza (righe 135-151, 184-203)

Ogni chiamata esegue lo script **da capo**, come se lo si lanciasse da riga di comando:

1. `load_data()` legge `bucket.data` e `count.data` (pickle) dalla **directory di lavoro corrente della JVM**. Se non esistono, crea un bucket vuoto;
2. `invivo_gov` calcola la firma e i candidati, e in modalità normale aggiunge lo stato con id `state_count`;
3. `state_count += 1` solo se non è una query (`-q`);
4. stampa `run_invivo` e salva di nuovo i pickle.

La "memoria" degli stati visti è quindi **su disco** e sopravvive ai riavvii. Gli id servono solo a contare: non si ricostruisce mai quale stato fosse.

---

## 3. Il ponte Java→Python (`lsh-invivo/.../lsh/jep/LSHInvivoJep.java`)

- **Estrazione dello script** (`extractPythonScripts`). `lshinvivo.py` sta nel jar (`python/lshinvivo.py`) e viene copiato una volta in `/tmp/groucho-py-XXXX/`.
- **Interprete** (`attachJEP`). C'è un unico `SharedInterpreter` **statico**: è CPython incorporato nella JVM tramite JNI. Ne derivano due requisiti:
  - `-Djava.library.path=<lsh-invivo>/target/jep-inst/jep/` (configurato nel surefire di `lsh-invivo/pom.xml`);
  - versioni di JEP allineate fra jar e libreria nativa (`jep-version` 4.3.2 in entrambi), altrimenti la JVM va in SIGSEGV.
- **Invocazione** (`invokeJepInerpreter`):
  1. costruisce una lista Python e la assegna con `eval("sys.argv = [...]")` (`configurePyArgv`). Il primo elemento `"foo-thisInRequiredBy-py/lshinvivo.py"` è finto e sostituisce il nome dello script;
  2. `runScript(lshinvivo.py)`: lo script gira come `__main__`, quindi esegue il blocco `argparse`;
  3. legge la variabile globale Python `run_invivo` con `getValue("run_invivo", Integer.class) != 0`.
- **Escaping** (`escapingUnxepectedChars`): sostituisce `'` con `"`, perché lo stato finisce dentro un letterale `'...'`. Mette fra virgolette le stringhe che iniziano con `-`, altrimenti `argparse` le prenderebbe per opzioni.
- **Serializzazione.** Un `synchronized(LOCK)` statico serializza tutte le chiamate all'interprete.
- **Reset** (`resetStateObserver`): chiude l'interprete, cancella `bucket.data` e `count.data`, poi lo ricrea.

> Nota di compatibilità: con `xxhash >= 2.0` le stringhe vanno codificate prima dell'hash. Lo fa l'helper `_xxh64` aggiunto in `lshinvivo.py`, che codifica in UTF-8 come faceva xxhash 1.x.

---

## 4. Il worker thread (`LSHInvivoJepWorker` + `ConditionToken`)

### Problema
Un interprete JEP può essere usato **solo dal thread che l'ha creato** (errore *"Invalid thread access"*). Un server REST o un'applicazione multithread invece chiama da molti thread.

> Per lo stesso motivo il surefire di `lsh-invivo` usa `reuseForks=false`: ogni classe di test gira in una JVM nuova, altrimenti l'interprete statico creato da una classe verrebbe riusato da un thread diverso.

### Soluzione
Un thread dedicato possiede l'interprete, e gli altri gli passano richieste:

```
thread chiamante                              worker (possiede JEP)
─────────────────                             ─────────────────────
crea Condition c + ConditionToken
lock; queue.add(token); workerCondition.signal()
while(!token.isResultReady()) c.await()  ───►  remove(token) → esegue su JEP
                                               salva il risultato in isStateUnknownLastResult
                                         ◄───  token.setResultReady(); c.signal()
legge isStateUnknownLastResult                 while(!resultFetched) c.await()
resultFetched = true; c.signal()         ───►  passa al token successivo
```

Il lato chiamante è implementato in `requesterSyncronizationLogic`, il lato worker in `run()`.

### Dettagli
- **`ConditionToken`** contiene il tipo di operazione (`isStateUnknown` / `markState` / `resetStateObserver`), lo stato, la `Condition` su cui aspetta il chiamante e i flag pronto/errore.
- **Errori.** Se Python lancia un'eccezione, il worker chiama `setResultCorrupted(e)` e `isResultReady()` **rilancia l'eccezione nel thread chiamante**: l'errore viene propagato.
- **Risultato condiviso.** Il risultato passa per un **unico campo** (`isStateUnknownLastResult`). È corretto solo perché il worker aspetta `resultFetched` prima di servire la richiesta successiva: le risposte vengono consegnate una alla volta.
- **Attesa del worker.** Fra un giro e l'altro il worker aspetta con `awaitNanos(TIMEOUT)`, dove `TIMEOUT = 20000` sono **nanosecondi** (20 µs), non millisecondi. È di fatto un busy-wait che consuma CPU *(da verificare)*.
- **Arresto.** `stopWorker()` imposta `isAlive = false` e aspetta su `stoppingCondition` che il worker chiuda l'interprete.

### Le due factory

| Factory | Restituisce | Uso |
|---|---|---|
| `StateObserverFactory` | `LSHInvivoJep` diretto | un solo thread |
| `ConcurrentStateObserverFactory` | singleton che avvia un `LSHInvivoJepWorker` in un nuovo `Thread` | multithread (REST) |

`LSHInvivoJepDriver` è uno stub vuoto (tutti i metodi `TODO`).

---

## 5. Il servizio REST (`groucho-lsh-rest`)

È un'app Spring Boot generata da Swagger (`io.swagger.Swagger2SpringBoot`), su `http://localhost:8080/groucho-state-observer` (vedi `application.properties`).

| Endpoint | Operazione |
|---|---|
| `POST /isunknown` (body = stato) | `isStateUnknown` |
| `GET /isunknown/{stateStringLSH}` | dovrebbe essere la variante LSH, ma `IsunknownApiController` chiama comunque `isStateUnknown` |
| `POST /mark`, `PUT /mark/{stateStringLSH}` | `markState` |
| `PUT /reset` | `resetStateObserver` |

- I servizi (`service/impl/*ApiServiceImpl`) usano `ConcurrentStateObserverFactory.getInstance()`, quindi tutte le richieste HTTP passano dal worker.
- In caso di `LSHException` il servizio risponde `404 NOT_FOUND`.
- **Client.** `rest_client/StateObserverRestClient` implementa la stessa interfaccia `StateObserver` via HTTP: un'applicazione strumentata può interrogare il servizio remoto senza caricare Python nel proprio processo. Se il server risponde `false` a `mark`, il client lancia `LSHException("Unmarked Stated: ...")`.
- **Configurazione dell'URL.** L'idea è che la proprietà `groucho.lsh.rest_client.urlBasePath` (`PropertyUtil.LSH_REST_CLIENT_URL_BASE_PATH_LABEL`) lo configuri, ma nessun codice la legge.

---

## 6. Cosa manca: l'integrazione con il governance manager

`lsh-invivo` **non dipende da `groucho-core`**, e nessun `GovernanceManager` del repository chiama `StateObserver`. L'LSH è un componente pronto ma **non collegato**.

L'integrazione naturale è un governance manager personalizzato:

```java
public class LSHGovernanceManager extends AbstractGovernanceManager {

    private final StateObserver observer;
    private final StateCarver carver = new StateCarver();

    public LSHGovernanceManager() throws LSHException {
        // in-process (multithread):
        observer = ConcurrentStateObserverFactory.getInstance().getStateObserver();
        // oppure remoto:
        // observer = new StateObserverRestClient("http://localhost:8080/groucho-state-observer");
    }

    @Override
    protected boolean runInvivoTestingSession(Context c) {
        try {
            String state = carver.carveAllFields(c.getInstrumentedObject(), 1); // stato → stringa
            if (observer.isStateUnknown(state)) {   // stato nuovo?
                observer.markState(state);           // registralo
                return true;                         // → esegui il test in-vivo
            }
        } catch (Exception e) {
            e.printStackTrace();                     // in caso di dubbio: non testare
        }
        return false;
    }
}
```

> Lo schizzo va adattato alle firme reali di `AbstractGovernanceManager` e `StateCarver`. Va anche deciso se fare `markState` prima o dopo l'esito del test.

### Punti aperti per la tesi
- **Overhead vs. sessioni risparmiate** rispetto a `ConfigurableGovernanceManager` con probabilità fissa (esperimenti A1/A2 in `SPERIMENTAZIONI.md`).
- **Effetto dei parametri** `k, n, r, b` sulla curva della §2.3.
- **In-process (JEP) vs. remoto (REST)**: latenza per chiamata e isolamento dal processo strumentato.
- **Qualità della rappresentazione dello stato**: quali campi includere, normalizzazione dei valori volatili.

---

## 7. Limiti dedotti dal codice *(da verificare)*

| # | Limite | Dove |
|---|---|---|
| 1 | **Stati più corti di 5 caratteri** non producono shingle: la firma resta tutta `"ffffffff"`, quindi tutti questi stati collidono fra loro e risultano "già visti". | `get_signature`, `state_minhashing` |
| 2 | **Dipendenza dal formato della stringa**: ordine dei campi e `toString`. Gli shingle tollerano piccole differenze, ma valori volatili (hash code, timestamp, `Object@1a2b3c`) rendono "nuovo" ogni stato. | `StateCarver` → LSH |
| 3 | **Costo per chiamata**: lo script viene ri-eseguito, rilegge e riscrive i pickle e ricrea le funzioni hash. Il costo cresce con la dimensione del bucket. | `__main__`, `load_data`/`save_data` |
| 4 | **File relativi alla directory di lavoro**: due processi lanciati dalla stessa cartella condividono (e possono corrompere) `bucket.data`; lanciati da cartelle diverse non condividono nulla. | `bucket_data_file = "bucket.data"` |
| 5 | **Escaping fragile**: backslash o a-capo nello stato possono rompere l'`eval` di `sys.argv`. | `configurePyArgv` |
| 6 | **Falsi positivi e negativi frequenti** attorno alla soglia, con `b=2, r=5`. | riga 174 |
| 7 | **Busy-wait** del worker (`awaitNanos(20000)` ns). | `LSHInvivoJepWorker.run` |
| 8 | **`GET /isunknown/{...}`** non distingue la variante LSH. | `IsunknownApiController` |
| 9 | **`urlBasePath`** definita ma mai letta. | `PropertyUtil` |
| 10 | **Nessun governance manager** usa l'LSH. | — |

---

## 8. Come provarlo

```bash
export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64

# test del modulo (installa jep e xxhash in target/jep-inst)
mvn -pl lsh-invivo test

# script Python da solo (dalla directory dove si vogliono bucket.data/count.data)
cd /tmp/lsh-prova
PYTHONPATH=~/tesi/groucho/lsh-invivo/target/jep-inst \
  python3 ~/tesi/groucho/lsh-invivo/py/lshinvivo.py -q "Contatore{valore=5,nome=abc}"   # 1 = nuovo
PYTHONPATH=~/tesi/groucho/lsh-invivo/target/jep-inst \
  python3 ~/tesi/groucho/lsh-invivo/py/lshinvivo.py    "Contatore{valore=5,nome=abc}"   # registra
PYTHONPATH=~/tesi/groucho/lsh-invivo/target/jep-inst \
  python3 ~/tesi/groucho/lsh-invivo/py/lshinvivo.py -q "Contatore{valore=6,nome=abc}"   # simile → 0?

# servizio REST
mvn -pl groucho-lsh-rest spring-boot:run   # oppure il jar in groucho-lsh-rest/target
curl -X POST -H 'Content-Type: application/json' \
  -d 'Contatore{valore=5}' http://localhost:8080/groucho-state-observer/isunknown
```

> Le ultime due ricette (script diretto e REST) sono da verificare sull'ambiente: il nome del goal Spring Boot e il `Content-Type` accettato dipendono dal `pom.xml` e dalle annotazioni Swagger di `groucho-lsh-rest`.

---

# Parte II — Alternative all'LSH

> Valutazioni di progetto, non ancora misure. Servono come base per la parte sperimentale della tesi.

## 9. Alternativa A: albero di astrazioni (dal generale al particolare)

### 9.1 La differenza di fondo

| | LSH (attuale) | Albero gerarchico |
|---|---|---|
| Domanda a cui risponde | "questa **stringa** somiglia a una già vista?" | "questo stato appartiene a una **classe di stati** già vista, e a quale livello di dettaglio?" |
| Rappresentazione | testo piatto (shingle di 5 caratteri) | struttura: tipo → campi → proprietà astratte → valori |
| Risposta | sì/no, probabilistica | esatta, con il **livello** a cui lo stato diventa nuovo |
| Conoscenza richiesta | nessuna (generico) | serve definire le astrazioni dei livelli |

L'LSH misura una **somiglianza testuale**, che non coincide con una somiglianza semantica:
- `valore=0` e `valore=-1` sono quasi identici come testo, ma per il testing sono un caso limite (cambio di segno, zero);
- `valore=1000` e `valore=1001` sono molto simili come testo e anche semanticamente, e qui l'LSH ha ragione per caso;
- un campo volatile (timestamp, `Object@1a2b3c`) rende "nuovo" uno stato che semanticamente è identico.

### 9.2 Struttura dell'albero

Ogni livello applica un'**astrazione** dello stato, sempre più fine:

```
livello 0: classe dell'oggetto           Contatore
livello 1: forma                         campi null / non-null, collezioni vuote / non vuote
livello 2: astrazione dei valori         valore: <0 | =0 | >0 ; size: 0 | 1 | molti
livello 3: valori concreti (o un hash)   valore=5, nome="abc"
```

Si scende l'albero con lo stato carvato. Il **primo livello in cui non esiste un nodo** dice quanto lo stato è nuovo:

| novità | decisione suggerita |
|---|---|
| nuovo al livello 1-2 (classe di comportamento mai vista) | test in-vivo con probabilità alta |
| nuovo solo al livello 3 (variante di una classe già vista) | probabilità bassa o nessun test |
| visto fino in fondo | nessun test |

È l'idea del *partizionamento in classi di equivalenza* e dei *valori limite* del testing classico, applicata a runtime.

### 9.3 Vantaggi rispetto all'LSH

1. **Granularità controllabile.** Invece di una soglia nascosta (0.87, legata a `b` e `r`), scegli il livello che conta come novità. Si può anche graduare la probabilità di sessione per livello, cosa che si integra bene con `ConfigurableGovernanceManager`.
2. **Spiegabilità.** Sai *perché* uno stato è nuovo ("prima volta con `valore < 0`"). Con l'LSH sai solo che nessuna banda ha colliso.
3. **Nessun falso positivo o negativo** al livello scelto: il confronto è esatto.
4. **Metrica di copertura gratuita.** Il numero di nodi per livello è una misura di "copertura degli stati" osservati in produzione.
5. **Robustezza ai campi volatili.** L'astrazione li scarta o li normalizza.
6. **Prestazioni.** Un albero o trie in Java puro, in memoria, costa microsecondi a query. L'implementazione attuale rilancia uno script Python via JEP e rilegge i pickle a ogni chiamata: in GROUCHO il collo di bottiglia non è l'algoritmo LSH ma questo meccanismo.

### 9.4 Svantaggi e rischi

1. **Le astrazioni vanno definite.** Si possono usare euristiche generiche per tipo (numeri → segno/zero, stringhe → vuota/non vuota, collezioni → 0/1/molti, riferimenti → null/non-null) oppure astrazioni specifiche del dominio, più efficaci ma meno automatiche. L'LSH invece funziona su qualunque stringa senza configurazione.
2. **Esplosione ai livelli bassi.** Al livello dei valori concreti quasi ogni stato è nuovo. Le foglie vanno trattate diversamente: con un hash, o con una similarità come l'LSH.
3. **Ordine dei livelli e dei campi.** In un trie il risultato dipende da quale campo metti prima. Una scelta sbagliata frammenta l'albero.
4. **Ricerca per similarità ad alta dimensione.** Gli alberi geometrici (KD-tree) degradano quando i campi sono molti (*maledizione della dimensionalità*), ed è il motivo per cui esiste l'LSH. Gli alberi metrici (BK-tree, VP-tree) sono un'alternativa, con lo stesso limite su dati molto grandi.
5. **Scala.** L'LSH è pensato per milioni di elementi. In un'esecuzione in-vivo è realistico avere da centinaia a qualche migliaio di stati distinti. A quella scala il vantaggio asintotico dell'LSH non conta, e conta di più la qualità della rappresentazione.

### 9.5 Variante ibrida

- **Livelli alti**: albero di astrazioni esatte, generiche per tipo, più eventualmente qualche astrazione di dominio.
- **Foglie**: un hash dei valori concreti, oppure l'LSH esistente, ma solo dentro il ramo raggiunto.
- **Decisione**: la probabilità di sessione dipende dal livello di novità.

Lo `StateCarver` esplora già i campi per riflessione con una profondità. Basterebbe fargli produrre una struttura (mappa campo → valore) invece di una stringa, e l'albero si costruisce da lì.

---

## 10. Alternativa B: novelty detection con distanze e cluster (ML non supervisionato)

In ML il problema di GROUCHO si chiama **novelty detection**: "questo stato è lontano da quelli visti finora?". I metodi più semplici si basano su distanze fra punti e su cluster, senza bisogno di etichette.

### 10.1 Prerequisito: lo stato diventa un vettore

Lo stato carvato va trasformato in un *feature vector*, con le stesse astrazioni dell'albero (§9.2):

| campo | feature |
|---|---|
| numerico (`int`, `double`) | valore normalizzato, più eventualmente segno ed è-zero |
| booleano | 0/1 |
| riferimento | null? 0/1 |
| stringa | lunghezza, vuota? (oppure hash in pochi bit) |
| collezione / array | size, vuota? |

Due accorgimenti sono indispensabili:
- **normalizzazione** (min-max o z-score): senza, un campo che vale migliaia domina la distanza;
- **ignorare i campi volatili** (timestamp, id, hash code).

### 10.2 Distanze

| distanza | quando usarla |
|---|---|
| **Euclidea** | feature numeriche normalizzate |
| **Manhattan (L1)** | più robusta a singoli campi molto diversi |
| **Coseno** | conta la "direzione", non la scala |
| **Hamming / Jaccard** | feature binarie o insiemi (è ciò che l'LSH approssima) |
| **Gower** | tipi misti (numerici + categorici + booleani): il caso tipico di un oggetto Java |

### 10.3 Metodi, dal più semplice

#### a) Distanza dal vicino più prossimo (1-NN / k-NN)
Tieni in memoria gli stati visti. Per uno stato nuovo calcoli la distanza dal più vicino: se è maggiore di una soglia τ, lo stato è nuovo e si esegue il test.
- **Pro**: banale, incrementale, esatto. È ciò che l'LSH approssima, e con poche migliaia di stati la ricerca esatta costa poco.
- **Contro**: la memoria cresce, e τ va scelta (ad es. un quantile delle distanze osservate, come il 95°).

#### b) Clustering online "leader" (sequential leader clustering)
È il più adatto a GROUCHO, perché gli stati arrivano in flusso:
```
per ogni stato x:
    c = centroide più vicino
    se dist(x, c) <= raggio:  assegna x a c, aggiorna c (media)  → stato noto
    altrimenti:               crea un nuovo cluster con x        → stato nuovo: test in-vivo
```
- **Pro**: memoria proporzionale al numero di cluster e non di stati, un solo parametro (il raggio), risultato interpretabile ("comportamento #7"), aggiornamento in O(numero di cluster).
- **Contro**: dipende dall'ordine di arrivo e dal raggio.
- Varianti più robuste: **online k-means** (k fisso) e **BIRCH**.

#### c) k-means / DBSCAN offline, poi distanza dal cluster
Si raccoglie un campione di stati (fase di *warm-up* o un'esecuzione precedente), si fa clustering, e a runtime si misura la distanza dal centroide più vicino.
- **k-means**: va scelto k, ad es. con il metodo del gomito o il coefficiente di silhouette.
- **DBSCAN**: non richiede k; i punti classificati come *rumore* sono già "anomali".
- **Contro**: il modello è statico, quindi se il comportamento in produzione cambia (*drift*) va riaddestrato.

#### d) Distanza di Mahalanobis
Si stimano media e covarianza degli stati visti. La distanza di Mahalanobis misura quanto uno stato è lontano tenendo conto delle correlazioni fra campi.
- **Pro**: una formula sola, statisticamente motivata, soglia derivabile dal chi-quadro.
- **Contro**: presuppone dati circa a "nuvola unica" (gaussiani), mentre gli stati software sono spesso a gruppi separati.

#### e) Local Outlier Factor (LOF)
Confronta la densità attorno al punto con quella dei vicini, quindi funziona anche quando i cluster hanno densità diverse. È una generalizzazione naturale del k-NN.

#### f) Isolation Forest
Costruisce alberi casuali che separano i punti con tagli su feature scelte a caso. I punti anomali vengono isolati in pochi tagli.
- È un approccio ad albero (§9), ma non supervisionato e senza astrazioni definite a mano.
- È robusto con molte feature e veloce.

#### Fuori dal "semplice"
One-Class SVM e autoencoder funzionano, ma richiedono più messa a punto e sono meno spiegabili. Vanno citati come lavoro futuro.

### 10.4 Da distanza a decisione

Invece di sì/no, il punteggio di novità può diventare una **probabilità di sessione**:
```
p = min(1, dist / τ)        // o una sigmoide
esegui il test in-vivo con probabilità p
```
Gli stati molto nuovi vengono quasi sempre testati, quelli vicini a stati noti raramente ma non mai. Questo evita di "fidarsi" ciecamente del modello.

Per l'avvio a freddo (*cold start*), i primi N stati si testano tutti oppure si usa la probabilità fissa di `ConfigurableGovernanceManager`.

### 10.5 Nel contesto di GROUCHO

- **Restare in Java.** Leader clustering e k-NN sono poche decine di righe; gli altri metodi si trovano in librerie Java come Smile, Weka ed ELKI. Si elimina il ponte JEP/Python, che oggi è la parte più costosa e fragile.
- **Dove agganciarli.** Nello stesso punto dell'LSH (§6): il metodo di decisione di un governance manager personalizzato, che riceve il `Context` e quindi `instrumentedObject`.
- **Limite da dichiarare.** "Distante" in uno spazio di feature non vuol dire per forza "comportamento diverso". La qualità dipende soprattutto dalle feature scelte, più che dall'algoritmo.

---

## 11. Confronto sperimentale proposto

### 11.1 Riepilogo delle alternative

| Approccio | Tipo di confronto | Parametri | Spiegabile | Incrementale | Dipendenze |
|---|---|---|---|---|---|
| Probabilità fissa (`ConfigurableGovernanceManager`) | nessuno | probabilità | — | sì | nessuna |
| LSH (attuale) | similarità testuale approssimata | `k, n, r, b` | poco | sì | Python + JEP |
| Albero di astrazioni | equivalenza esatta per livelli | astrazioni, livello di novità | molto | sì | nessuna (Java) |
| Ibrido albero + hash/LSH | esatto in alto, similarità nelle foglie | astrazioni + soglia | abbastanza | sì | Java (+ eventuale LSH) |
| k-NN con soglia | distanza esatta dal più vicino | distanza, τ | abbastanza | sì | nessuna (Java) |
| Leader clustering online | distanza dal centroide | distanza, raggio | molto ("cluster #n") | sì | nessuna (Java) |
| k-means / DBSCAN offline | distanza dal cluster | k / eps, minPts | abbastanza | no (riaddestramento) | libreria Java |
| Mahalanobis | distanza statistica | soglia (chi-quadro) | abbastanza | sì (stime incrementali) | nessuna (Java) |
| LOF | densità locale | k, soglia | poco | parziale | libreria Java |
| Isolation Forest | profondità di isolamento | n. alberi, campione, soglia | poco | no (riaddestramento) | libreria Java |

### 11.2 Raccomandazione

1. **Principale**: leader clustering online con distanza di Gower sulle feature astratte. È semplice, incrementale e spiegabile, e i cluster sono "classi di comportamento".
2. **Baseline "ML"**: Isolation Forest.
3. **Baseline esistenti**: probabilità fissa e LSH.
4. **Opzionale**: albero di astrazioni / ibrido, se le astrazioni di dominio sono facili da definire per i casi di studio.

### 11.3 Metriche

| Metrica | Cosa misura |
|---|---|
| Sessioni in-vivo eseguite | overhead introdotto |
| Tempo per decisione | costo del governance manager stesso |
| Mutanti uccisi (ad es. PIT sulle classi testate in-vivo) | efficacia nel trovare difetti |
| Classi di stato distinte coperte | diversità degli stati testati |
| Memoria occupata dal modello | scalabilità |

### 11.4 Risultato atteso

L'alternativa è migliore dell'LSH se:
- trova gli stessi difetti con meno sessioni, o più difetti con lo stesso numero di sessioni, oppure
- a parità di risultati è molto più veloce (niente JEP/Python) ed è spiegabile.

### 11.5 Passi di implementazione

1. Estrattore di feature generico via riflessione, a partire da `StateCarver` (struttura campo → valore invece di stringa).
2. Interfaccia comune `NoveltyDetector { double noveltyScore(Object state); void observe(Object state); }`.
3. Un governance manager unico, parametrizzato dal `NoveltyDetector` tramite proprietà nel file di configurazione.
4. Implementazioni: `LeaderClusteringDetector`, `KnnDetector`, `IsolationForestDetector`, un adapter `LshDetector` su `StateObserver`, `AbstractionTreeDetector`.
5. Esperimenti sugli stessi casi del README (§ R1–R6 di `SPERIMENTAZIONI.md`) e sulla demo `Contatore`.
