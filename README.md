# EriPulse 0.1.0-alpha.1

Profiler ponctuel Minecraft **Forge 1.20.1 (47.4.23+), Java 17**, par EriniumGroup. Première alpha privée testée, pas une version finale. EriPulse reste inactif en dehors d’une capture. Il n'envoie aucun rapport sur Internet.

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

## Validation / limitations

- 14 unit tests and 2 native Forge GameTests passed. Integrated real client: 183 frame-interval and 183 scoped OpenGL timing samples; actual client system/OSHI data. Native server: world snapshots and deep JFR (1,120 events). Short R5 server captures ended before the asynchronous OS sample finished; the viewer explicitly shows this, not invented RAM or CPU data. Use a longer capture for these measurements.
- OpenGL timings are render-event brackets, not overall GPU utilization. No per-mod GPU usage, authenticated dedicated multiplayer, comprehensive dependency/network ownership, or measured capture overhead claim yet. GameTests are not paced production TPS benchmarks. Thread stacks are sampled evidence; no exact function self time, inclusive attribution or causal diagnosis from a stack alone.
- Viewer FR/EN, offline, local report import and summary export; actual R5 reports tested at 1440 and 390 px. Reports can contain stack/class names and diagnostic system information; inspect before sharing. Do not publish private reports.
