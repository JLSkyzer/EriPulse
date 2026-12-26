# EriPulse
Profiler Minecraft Forge 1.20.1 (Java 17) par EriniumGroup.
Objectif : comprendre **où, quand et pourquoi** la latence apparaît sur serveur et client.
Le rapport local versionné JSON doit être lisible directement par une IA, et importable dans le lecteur web sans envoi réseau.
Le premier lot est en développement ; voir ROADMAP.md pour les preuves et limites.
Sources de conception : [Spark](https://spark.lucko.me/docs/Command-Usage), [Spark Viewer](https://github.com/lucko/spark-viewer), [JFR JDK17](https://docs.oracle.com/en/java/javase/17/troubleshoot/troubleshoot-performance-issues-using-jfr.html).
Commandes prévues : /eripulse start [durée secondes], /eripulse stop, /eripulse status (serveur admin) ; /eripulsec pour le client local.

## Lecteur / viewer
Ouvrir tools/viewer/index.html dans un navigateur, importer un rapport JSON local. / Open tools/viewer/index.html in your browser and import a local JSON report. Aucun upload / no upload. Vue initiale avec chronologie, threads, signaux non causaux, couverture et export résumé ; limitations dans ROADMAP.md. Le client et le GPU ne sont pas encore validés.
