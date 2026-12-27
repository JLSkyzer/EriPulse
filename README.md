# EriPulse 0.1.0-alpha.2

Profiler ponctuel Minecraft **Forge 1.20.1 (47.4.23+), Java 17**, par EriniumGroup. Alpha publique de diagnostic, testée en client et serveur. Les limites de mesure restent explicites. EriPulse reste inactif en dehors d’une capture. Il n'envoie aucun rapport sur Internet.

**Téléchargement / Download:** [GitHub Release v0.1.0-alpha.2](https://github.com/JLSkyzer/EriPulse/releases/tag/v0.1.0-alpha.2) — mod JAR, sources, lecteur/viewer.

## Français — démarrage rapide

1. Place le JAR (pas `-sources.jar`) dans `mods/` du client à analyser, du serveur à analyser, ou des deux. Redémarre le jeu/serveur après installation.
2. Reproduis le problème et lance une capture de 60 s : `/eripulsec start 60` côté client ou `/eripulse start 60` côté serveur (permission opérateur niveau 2). Durée réglable de 10 à 300 s. Les commandes `status` et `stop` indiquent le statut ou arrêtent/exportent.
3. Pour analyser les piles et événements JVM plus en profondeur : `/eripulsec deep 60` ou `/eripulse deep 60`. JFR observe la JVM entière : les événements ne sont pas tous attribuables à un seul thread, mod ou côté logique. Le mode approfondi peut avoir un surcoût.
4. Récupère le JSON dans `eripulse-reports/` du dossier de jeu/serveur. Ouvre `tools/viewer/index.html` (ou `viewer/index.html` dans le ZIP) dans ton navigateur, puis importe le JSON. Il reste sur ta machine. Utilise le fichier JSON complet pour l’IA ; le résumé local est un aide-mémoire, pas un remplacement de la preuve.
5. Lis d’abord la timeline et la couverture. Compare temps de frame, travail du rendu, tick serveur, mémoire, GC et JFR. Une donnée absente reste indisponible. Lorsque la cause a été corrigée, tu peux retirer EriPulse au prochain redémarrage.

## English — quick start

1. Place the mod JAR (not the sources JAR) in `mods/` on the client or server to diagnose, or both. Restart after installation.
2. Reproduce the issue and run `/eripulsec start 60` locally or `/eripulse start 60` on the server (operator permission level 2). Duration: 10–300 seconds. `status` shows state, `stop` stops/exports.
3. Use `/eripulsec deep 60` or `/eripulse deep 60` for additional JVM/JFR events. JFR is JVM-wide, so its events do not prove a specific mod or logical side caused a slowdown. Deep capture may add overhead.
4. Find the JSON in `eripulse-reports/` under the game/server directory. Open `tools/viewer/index.html` (or `viewer/index.html` in the ZIP), choose the report. No upload. Share the full JSON with an AI for analysis, not only the optional summary.
5. Compare frame intervals, render work, server tick work, memory, GC, JFR and coverage. Missing data stays unavailable. Remove the mod at the next restart once the issue is resolved.

## Couverture / Coverage

| Mesure / Metric | Capture | Limite / Limit |
| --- | --- | --- |
| FPS, frame time, 1% / 0.1% low | Client | Min. samples, not display refresh |
| Tick work, dimension brackets, loaded world counts | Server | Wall time, not per-mod exclusive CPU |
| JVM, heap, GC, thread CPU, sampled stacks | Both | Samples and overlapping durations are not additive |
| JFR allocations, parks, sleep, file/socket events | Deep | Statistical weights; no payload, endpoint or file path |
| Origin of declared mod archive classes | Deep | Candidate caller and ambiguity, not injection ownership |
| System CPU, process CPU, RAM, disk and adapter inventory | Both | Asynchronous sample with timestamp; unavailable when unsupported |
| OpenGL event timing | Client | Bracket GPU duration, not utilization percentage or per-mod GPU |
| Packet object counts and uncompressed codec bytes | Both | Different observation boundaries; not actual wire bytes or latency |
| Collector costs and drops | Both | Diagnostic overhead is not zero |

### FR — qualification historique alpha.1
Les 23 tests unitaires et 3 GameTests de la suite unifiée ont réussi. La capture cliente native a observé 363 intervalles de frame et 363 brackets OpenGL ; le serveur a enregistré 145 observations par dimension (mode deep), 45 en standard, sans perte, ainsi que 1 301 événements JFR en deep. Le lecteur hors ligne a été vérifié sur rapports réels client/serveur à 1 440 et 390 px, y compris les dimensions, le réseau, les données absentes et les entrées invalides. Ces chiffres sont des observations de test, pas des performances garanties. Les résultats d'archive tierce, la charge réelle de modpack, l'authentification dédiée et les plateformes non testées doivent être distingués des mesures disponibles. Ne déduis pas un coût exclusif, un débit réseau filaire ou une utilisation GPU globale à partir de ces observations. Pour comparer avant/après, reproduis la même scène, durée et mode, et regarde couverture et coûts du collecteur. Le rapport contient potentiellement des noms de classe et des informations système : vérifie avant partage.

### EN — historical alpha.1 qualification
The unified suite passed 23 unit tests and 3 native GameTests. Native client capture observed 363 frame intervals and 363 OpenGL brackets; server capture recorded 145 observations per dimension in deep mode, 45 in standard, without loss, and 1,301 deep JFR events. The offline viewer was tested on real client/server reports at 1,440 and 390 px, including dimension and network panels, missing data and invalid inputs. These are test observations, not guaranteed performance. External archive qualification, a real modpack workload, authenticated dedicated multiplayer and untested platforms remain distinct from available measurements. Do not infer exclusive costs, wire bandwidth or global GPU utilization from these data. Compare the same scene, duration and mode before and after a fix; check coverage and collector costs. Reports may contain class names and system diagnostics: review before sharing.

## 0.1.0-alpha.2 — 2026-12-27

### Français
- En mode deep, les agrégats JFR continuent sur toute la fenêtre retenue : les attentes longues ne consomment plus le quota de preuve des échantillons CPU ou allocations. Les seuils Sleep/Park sont de 20 ms ; rétention JFR, pertes de détail et troncatures sont explicitement distinguées.
- Arbre d’appels agrégé à partir de toutes les piles JFR retenues, par catégorie et rôle de thread : compte, durée ou poids en octets, inclusif/propre/omis, pourcentages calculés dans le même groupe. La profondeur source JFR, les piles absentes et les budgets de nœuds restent visibles ; ce n’est pas un temps CPU exclusif exact.
- Résolution des classes de mod observées après l’arrêt, par recherche exacte dans les archives déclarées, avec ambiguïtés et limites. Pas d’indexation exhaustive des ressources au démarrage.
- Collecte système asynchrone à cadence adaptative, coût CPU et allocations mesurés du worker, coût d’export deep séparé. Le coût total JVM doit toujours être évalué via une comparaison avec/sans capture.
- Lecteur hors ligne FR/EN : navigation dans l’arbre, données anciennes compatibles, pertes et coûts détaillés. Taille maximale de fichier 64 MiB.

**Qualification et limites :** 30 JUnit, 3 GameTests Forge, lecteur vérifié sur trois rapports réels à 1440 et 390 px. Test client ABBA isolé (A/B/B/A, 180 s par phase, mêmes 609 chunks, 1280×720, VSync), deux deep de 24 691 et 28 038 événements JFR jusqu’à environ 190 s, 6 414 et 6 465 nœuds. FPS équivalents de début de rendu : 30,91 / 30,75 / 30,72 / 31,05 ; 20 TPS. CPU total du processus sur les quatre fenêtres : 36,98 / 77,08 / 85,83 / 30,02 s. Workers OS deep : 12,13 et 14,13 s CPU, 6,63 et 8,61 Go d’allocations cumulées (pas RAM résidente). Pointes d’intervalle de frame observées : 34,69 / 146,89 / 137,19 / 41,63 ms. Les résultats prouvent les mécanismes sur cette scène, pas un surcoût négligeable, ni les performances du modpack de l’utilisateur. Le coût du deep reste significatif ; privilégier le mode standard pour établir la référence et utiliser deep ponctuellement. La suite doit alléger davantage le worker OS, approfondir l’échantillonnage, la rétention mémoire et les timings par mod/étape.

### English
- Deep JFR aggregates cover the retained recording window: long waits no longer exhaust CPU/allocation evidence budgets; Sleep/Park threshold is 20 ms. Source retention, detail omissions and truncation are separately reported.
- Aggregated call trees include all retained JFR events by category and thread role, with inclusive/self/omitted counts, durations or byte weights and consistent group denominators. Source stack truncation, missing stacks and node budgets are explicit; this is not exact exclusive CPU time.
- Exact lookup of observed mod classes across declared archives after capture stops; ambiguous and partial attribution remains explicit. No startup resource indexing.
- Adaptive asynchronous OS sampling, measured worker CPU/allocation costs and separate deep export costs. Total JVM overhead still needs an A/B comparison.
- Bilingual offline viewer with call tree navigation, backward compatibility, costs/losses and 64 MiB file limit.

**Qualification and limits:** 30 JUnit tests, 3 native Forge GameTests, three real reports viewed at 1440 and 390 px. Isolated client ABBA (180 s per phase, same 609 chunks, 1280×720, VSync): two deep recordings had 24,691 and 28,038 JFR events until about 190 s, and 6,414 and 6,465 tree nodes. Render-start rates 30.91 / 30.75 / 30.72 / 31.05, 20 TPS; process CPU seconds 36.98 / 77.08 / 85.83 / 30.02. OS worker costs 12.13 and 14.13 CPU seconds, 6.63 and 8.61 GB cumulative allocation (not resident RAM). Max frame intervals 34.69 / 146.89 / 137.19 / 41.63 ms. Deep overhead is still significant, and this scene is not a real large-modpack benchmark. Use standard for a baseline and deep as a targeted diagnostic. Future work: further OS worker improvements, main-thread sampling, heap retention, and per-mod/stage timing.

Voir / See [CHANGELOG.md](CHANGELOG.md).
