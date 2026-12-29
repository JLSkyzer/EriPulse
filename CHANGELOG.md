# Changelog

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


## 0.1.0-alpha.3 — 2026-12-29

- FR : sondes système asynchrones optimisées, coût du profileur explicite, échantillonnage principal ciblé, histogramme heap et objets anciens à la demande ; timings gameplay, agent optionnel Mixin/EventBus, GPU asynchrone et surcouches par provenance, pires ticks/images, contexte, alertes et comparaison locale FR/EN. Compatibilité minimale Forge 47.4.20 testée dans un pack de 342 mods. Les limites de mesure sont dans QUALIFICATION.md.
- EN: optimized asynchronous system probes, explicit profiler cost, targeted main-thread sampling, on-demand heap histogram and old-object paths; gameplay timing, optional Mixin/EventBus agent, asynchronous GPU stage timings and overlay provenance, worst ticks/frames, context, reliability warnings and bilingual offline comparison. Minimum Forge 47.4.20 tested with 342 mods. Measurement limits are documented in QUALIFICATION.md.
