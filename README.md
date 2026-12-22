# Bareos Android App

Native Android-App für den **Bareos Director** (Bareos 23, 25 und neuer). Sie ersetzt die Bedienung der
Bareos-Weboberfläche auf dem Handy: eigene Oberfläche für kleine Bildschirme, kein Webseiten-Wrapper.
Die App spricht direkt das Console-Protokoll des Directors (Port 9101), wie `bconsole`.

> Inoffizielles Projekt, nicht mit Bareos verbunden. Entwickelt und getestet auf einem Gerät mit
> 6,56" / 720×1612 (hochkant).

## Funktionen

| Bereich | Inhalt |
|---|---|
| Übersicht | laufende Jobs (aktualisiert sich selbst), Ergebnisse der letzten 24 Stunden, Gesamtzahlen, letzter Stand je Job |
| Jobs | Liste mit Filtern (Status, Job, Client, Zeitraum), Details, Joblog mit Textsuche und hervorgehobenen Fehlern, Button „Dateien“: alle Dateien, die ein Job gesichert hat, mit Filter |
| Aktionen | Job starten (Client, Level, FileSet, Pool, Storage, Priorität, Zeitpunkt), abbrechen, erneut ausführen |
| Restore | Client, Backup-Stand mit Suchmaske (JobId, Level, Zeitraum, Storage), Dateibaum mit Mehrfachauswahl, Dateisuche mit Platzhaltern (auswählbare Treffer), Dateiversionen, Ziel-Client, Restore-Job, Zielpfad, Ersetzen-Regel, Plugin-Optionen |
| Weiteres | Clients, Zeitpläne, Job-Definitionen (aktivieren/deaktivieren), Storages inkl. Autochanger, Pools, Volumes, FileSets (mit Include- und Exclude-Pfaden), Dateisuche über Jobs hinweg, Director-Status und -Meldungen, freie Konsole, Analyse mit Diagrammen |

Alle verändernden Aktionen fragen vorher nach. Oberfläche auf Deutsch, helles und dunkles Design.

## Dateisuche

Gesucht wird mit `*` und `?` ohne Beachtung der Groß-/Kleinschreibung. Ohne Platzhalter gilt „enthält“.
Steht ein `/` im Muster, wird der ganze Pfad geprüft, sonst nur der Dateiname.

- **Im Restore:** Suchfeld über dem Dateibaum. Treffer lassen sich ankreuzen und wie Dateien aus dem Baum wiederherstellen.
- **Dateisuche** (unter „Mehr“): eingrenzbar auf Client, Zeitraum und Level. Jeder Treffer zeigt Pfad, Job, Client,
  Backup-Zeitpunkt, Level, Größe und Änderungsdatum.

Der Director hat keine Suche über alle Jobs. Die App fragt deshalb je Job `list files` ab und filtert selbst; dabei werden
höchstens so viele Jobs durchsucht, wie in der Maske eingestellt (neueste zuerst). Jobs mit sehr vielen Dateien
(Antwort über 64 MB, grob einige Hunderttausend Dateien) können nicht durchsucht werden und werden gemeldet.

## Voraussetzungen

- Android **15 oder neuer** (minSdk 35)
- Ein Bareos Director 23, 25 oder neuer, vom Handy aus erreichbar auf Port 9101 (WLAN oder VPN)
- Eine **Console** (Name und Passwort) mit passendem Profil. Dieselbe wie für die Weboberfläche genügt,
  zum Beispiel mit dem Profil `webui-admin`. Was die App darf, bestimmt allein dieses Profil.
- Zum Selbstbauen: JDK 17, Android SDK (compileSdk 37.1), Gradle 9.9

Port 9101 nicht direkt ins Internet freigeben.

## Anmeldung und Sicherheit

Die Verbindung ist immer verschlüsselt, nie im Klartext, auch nicht als Rückfall.

- **Nur Passwort**: TLS-PSK mit dem Console-Passwort, ohne Zertifikate. Funktioniert auch mit selbst
  signierten Zertifikaten am Server, da keines ausgetauscht wird. Bei Directoren mit
  `TLS Verify Peer = yes` weicht die App auf TLS 1.2 aus.
- **Zertifikat**: nötig, wenn der Director `TLS Allowed CN` verlangt (oder Bareos 26 mit
  `TLS Verify Peer = yes`). Drei PEM-Dateien werden importiert: CA, Client-Zertifikat, privater Schlüssel
  (ohne Passphrase). Das Server-Zertifikat muss zur CA passen und den erwarteten Namen tragen.
- **Zertifikat, sonst Passwort**: Rückfall auf das Passwort; „Verbindung testen“ zeigt den genutzten Weg.

Console-Name und Passwort werden auch bei Zertifikatsanmeldung benötigt.
Zugangsdaten, Zertifikate und Schlüssel liegen AES-GCM-verschlüsselt auf dem Gerät (Schlüssel im Android
Keystore), sind vom Android-Backup ausgenommen und erscheinen in keinem Log.

## Verhalten bei Netzausfall

Die App stürzt nicht ab. Bei Ausfall bleiben die zuletzt geladenen Daten mit „Offline“-Hinweis sichtbar,
lesende Abfragen verbinden einmal neu. Starten, Abbrechen, Restore und Aktivieren/Deaktivieren werden
**nie automatisch wiederholt**: bricht die Verbindung dabei ab, meldet die App „Ergebnis unbekannt“ und
verweist auf die Jobliste. Ein Netzwechsel beendet laufende Befehle sofort.

## Einschränkungen

- Eine Servereinstellung (kein Mehrfach-Profil), nur Hochformat.
- Keine Hintergrund-Benachrichtigungen, kein Bearbeiten der Bareos-Konfiguration.
- Schlüssel mit Passphrase werden nicht unterstützt.
- Aktivieren/Deaktivieren gilt, wie in `bconsole`, nur bis zum Neuladen der Director-Konfiguration.
- Die Jobliste lädt alle Treffer des Zeitraums auf einmal (Bareos 23 kennt dafür kein Paging); bei sehr
  langer Historie dauert das.
- FileSet-Einträge mit Listendatei (`File = "</pfad"`) oder Programm (`|befehl`) kennzeichnet die App. Ihren Inhalt kann sie nicht
  anzeigen: Die Datei liegt auf dem Director-Server oder dem Client, die Konsole kann sie nicht lesen. Stattdessen zeigt der Knopf
  „Zuletzt gesichert (Katalog)“ den Ordnerbaum des neuesten Full-Backups mit diesem FileSet (Stand des letzten Laufs).
- Die Dateisuche findet nur Dateien, die ein Job selbst gesichert hat; bei Inkrementen also nur die geänderten.
- Der Storage-Filter im Restore blendet Backups ohne eigene Daten aus (sie liegen auf keinem Volume).
- Meldungen des Directors bleiben englisch. Keine App-Sperre, kein Screenshot-Schutz.
- Autochanger-Befehle wurden nur auf ihren Befehlstext geprüft, nicht an echter Hardware.
- PAM-Anmeldung nur gegen Bareos 23 getestet.
- Hängt der Server bei Restore oder Autochanger ohne Netzwechsel, wartet die App bis zu 15 Minuten.

## Aufbau

- `core/`: reines Kotlin/JVM, ohne Android-Abhängigkeit: Protokoll (TLS-PSK und Zertifikat über
  Bouncy Castle), Sitzung mit Netzausfall-Regeln, Abfragen und Befehle. Gegen echte Directoren testbar.
- `app/`: Jetpack Compose, verschlüsselte Einstellungen, Bildschirme.
- `testenv/`: Testserver (Bareos 23/25/26) und Android-Emulator als `systemd-nspawn`-Container,
  mit Skript zum restlosen Löschen.

## Bauen und testen

```bash
. ./env.sh            # setzt SDK-/Gradle-Pfade; erwartet .tools/gradle-9.9.3-bin.zip
g :core:test :app:testDebugUnitTest
g :app:assembleRelease
```

Für ein signiertes Release einen Schlüssel unter `keystore/release.p12` (PKCS12, Alias `bareos`) und das
Passwort in `keystore/password.txt` ablegen. Beides gehört nicht ins Repository.

Tests gegen echte Directoren (Linux mit `systemd-nspawn`, `debootstrap`, root):

```bash
export DEBS_OUT=~/bareos-debs   # Pakete: 25.1.3-132/ und 26.0.0*-132/ mit den bareos-*.deb
export URL23=<URL einer ZIP mit den Bareos-23-Paketen>
testenv/create.sh 25            # auch 23 und 26
testenv/test-all.sh             # alle Versionen, auch mit Zertifikats-Director
testenv/emu.sh create && testenv/emu.sh start && g :app:connectedDebugAndroidTest
testenv/destroy.sh              # alles wieder löschen
```

Die Testserver nutzen ausschließlich Wegwerf-Zugangsdaten (`secret`) und Wegwerf-Zertifikate.

## Spenden

Gefällt dir die App? Über eine Spende freue ich mich:
[PayPal-Spende](https://www.paypal.com/donate/?hosted_button_id=TBM9JUQ63CV58)

## Lizenz

MIT, siehe [LICENSE](LICENSE).
