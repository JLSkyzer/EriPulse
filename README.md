# EriPulse 0.1.0-alpha.3

Profiler de diagnostic ponctuel / On-demand diagnostics profiler for **Minecraft Forge 1.20.1 (47.4.20+), Java 17** by EriniumGroup. Client et serveur, FR/EN, rapports JSON locaux et lecteur hors ligne. No report is uploaded by EriPulse.

[Releases](https://github.com/JLSkyzer/EriPulse/releases) · [Changelog](CHANGELOG.md) · [Qualification and limitations](QUALIFICATION.md)

## Français — démarrage rapide

1. Place le JAR Forge dans `mods/` du client, du serveur, ou des deux. Ne mets pas le JAR sources ou les JARs d’instrumentation dans `mods/`.
2. Reproduis le problème et démarre une capture standard : `/eripulsec start 60` (client) ou `/eripulse start 60` (serveur, opérateur niveau 2). Durée : 10–300 secondes.
3. Pour approfondir les piles et événements JVM : `/eripulsec deep 60` ou `/eripulse deep 60`. Pour inspecter le heap : `/eripulsec deep-heap 60` ou `/eripulse deep-heap 60` ; cette inspection peut provoquer une pause. Réserve-la aux problèmes de mémoire.
4. Ajoute des repères pendant la capture : `/eripulsec mark inventaire ouvert` ou `/eripulse mark arrivée des joueurs`. `status` affiche l’état de la capture ; `stop` arrête et exporte.
5. Ouvre le JSON dans `eripulse-reports/` avec `viewer/index.html` du ZIP lecteur (ou `tools/viewer/index.html` dans le dépôt). Le rapport reste sur ta machine. Pour une IA, fournis le JSON complet après vérification de son contenu.
6. Compare deux captures de même scène, durée et réglages avec le comparateur du lecteur. Commence en standard, utilise deep pour le diagnostic détaillé. Retire EriPulse au prochain redémarrage si tu n’en as plus besoin.

## English — quick start

1. Put the Forge mod JAR in the client or server `mods/` folder, or both. Do not put the sources JAR or instrumentation JARs in `mods/`.
2. Reproduce the problem, then start a standard capture: `/eripulsec start 60` (client) or `/eripulse start 60` (server, permission level 2). Duration: 10–300 seconds.
3. Use `/eripulsec deep 60` or `/eripulse deep 60` for more JVM and stack evidence. Use `/eripulsec deep-heap 60` or `/eripulse deep-heap 60` only when heap inspection is needed; it may pause the JVM.
4. Add capture markers: `/eripulsec mark inventory open` or `/eripulse mark players joining`. Use `status` for capture state and `stop` to stop and export.
5. Open the JSON in `eripulse-reports/` with `viewer/index.html` in the viewer ZIP (or `tools/viewer/index.html` in this repository). Reports stay local. Review the complete JSON before sharing it with an AI.
6. Compare reports from the same scene, duration and settings. Use standard as a baseline and deep as a targeted diagnostic. Remove EriPulse at the next restart when no longer needed.

## Instrumentation optionnelle / Optional launch instrumentation

FR : le JAR Forge fonctionne seul. Pour mesurer les callbacks Mixin et écouteurs EventBus compatibles, placer `eripulse-mixin-agent.jar` et `eripulse-mixin-bridge.jar` côte à côte hors de `mods/`, puis ajouter `-javaagent:<chemin-absolu-vers-eripulse-mixin-agent.jar>` aux arguments JVM de l'instance de test. L'agent ne s'attache pas dynamiquement : retire l'argument au prochain démarrage. Garde les deux JARs de même version. Seuls les callbacks reconnus sur les threads observés sont mesurés.

EN: the Forge mod works without the agent. To time recognized Mixin callbacks and compatible EventBus listeners, place `eripulse-mixin-agent.jar` and `eripulse-mixin-bridge.jar` alongside each other outside `mods/` and add `-javaagent:<absolute-path-to-eripulse-mixin-agent.jar>` to the JVM arguments. The agent does not attach dynamically; remove the argument on the next launch. Keep both JARs from the same version. Only recognized callbacks on observed threads are timed.

## Couverture / Coverage

| Mesure / Metric | Capture | Limite / Limit |
| --- | --- | --- |
| FPS, frame intervals, 1% / 0.1% low, worst frames | Client | Not display refresh; minimum sample counts |
| TPS, tick, dimensions, entities, block entities, chunks, datapack functions | Server | Inclusive wall times, not exclusive CPU |
| Main thread sampling, JFR call trees and allocation evidence | Both / deep | Sampled, missing and truncated evidence explicit |
| On-demand heap histogram and sampled old-object paths | Deep-heap | Shallow size, not exact retained-size graph |
| Recognized Mixin/EventBus callback times | Deep + optional agent | Bounded, partial class/namespace provenance |
| Render CPU and asynchronous OpenGL GPU timestamps, stage and overlay evidence | Client | Partial observations; not global GPU utilization |
| Packet events and codec bytes | Both | Not actual on-wire bytes |
| System/process CPU, RAM, disk, adapters, GC, collector cost | Both | Asynchronous and platform-dependent |
| Capture context, observed changes, reliability and comparison | Both | No causal claim; compare like-for-like |

## Qualification / Acceptance

La [grille des onze points](QUALIFICATION.md) documente les mécanismes testés, les mesures réelles et leurs limites. Sur le pack de 342 mods, les phases sans capture et deep avec agent ont conservé 20 TPS ; le débit de rendu moyen mesuré était 117,654 FPS sans capture et 100,859 FPS en deep (−14,27 %). L’impact est temporaire et demeure significatif. Côté client, une passe de référence et une passe deep servent à distinguer le coût de capture du problème observé. Côté serveur, utiliser deep si nécessaire ; 20 TPS lors du test ne signifie pas un coût CPU/RAM nul.

See the [eleven-point qualification checklist](QUALIFICATION.md) for measured mechanisms and limitations. The real 342-mod run measured 117.654 FPS without capture and 100.859 FPS with agent-enabled deep capture (−14.27%), with 20 TPS in both. The temporary overhead remains material. Use a standard baseline and targeted deep capture on the client; deep on the server when useful. Unchanged TPS in the test is not a guarantee of zero CPU or memory cost.

Missing data is never zero. Inclusive timings, overlapping brackets, sampled paths and partial mod provenance are not proof that a mod caused a slowdown. Review the report before sharing. Forge 47.4.20+ required; other Minecraft versions, loaders, platforms and authenticated multiplayer configurations are not certified by these tests.
