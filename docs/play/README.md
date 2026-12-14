# Google Play screenshots

The first panel shows how to preview and change a group ringtone. The next three show the group list, bulk assignment and search. Each image uses the app's Compose screens with fictional contacts.

## Feature graphics

[English](en-US/en-US-feature.png) · [Deutsch](de-DE/de-DE-feature.png) · 1024 × 500 RGB PNGs. The same script regenerates both graphics and the screenshots.

## Phone previews

| Ringtone | Groups | Selection | Search |
| --- | --- | --- | --- |
| ![Preview the Family ringtone](en-US/phone/01-ringtone.png) | ![Groups and member counts](en-US/phone/02-groups.png) | ![Assign two contacts](en-US/phone/03-select.png) | ![Find members of Friends](en-US/phone/04-search.png) |
| ![Klingelton für die Familie](de-DE/phone/01-ringtone.png) | ![Gruppen und Mitgliederzahlen](de-DE/phone/02-groups.png) | ![Zwei Kontakte zuordnen](de-DE/phone/03-select.png) | ![Mitglieder der Gruppe Freunde finden](de-DE/phone/04-search.png) |

## Regenerate

Run `./scripts/play/screenshots.sh` from the repository root with JDK 17 and the project's Android build SDK. On macOS the script selects JDK 17 with `java_home`. The first run downloads the Robolectric runtime. No device, emulator, contacts permissions or Play credentials are needed.

1. [PlayScreenshots.kt](../../app/src/playScreenshots/PlayScreenshots.kt) renders the production composables in a JVM test host with a fixed light theme. The fixtures, locales and screen sizes live here. It selects and searches using Compose test actions. Raw captures go to `app/build/play-captures/`.
2. [Render.java](../../scripts/play/Render.java) adds localized headlines and artwork to the phone captures. The typeface is [Bricolage Grotesque ExtraBold](../../scripts/play/assets/FONT-LICENSE.txt). To change only the artwork, edit the panel definitions and run `java -Djava.awt.headless=true scripts/play/Render.java` with JDK 17.
3. Review the numbered PNGs in each folder before uploading. The generator replaces these files locally. It never uploads them or changes a release.

## Listing assets

| Locale | Phone · 1080 × 1920 | Tablet · 2304 × 1296 |
| --- | --- | --- |
| English | [Phone](en-US/phone) | [Tablet](en-US/tablet) |
| Deutsch | [Smartphone](de-DE/phone) | [Tablet](de-DE/tablet) |

All exports are opaque RGB PNGs. Tablet images show the full landscape UI without extra copy. See [Google Play's preview asset guidance](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en). Check the system ringtone picker, provider writes, and device-specific fonts and colors on hardware before publishing the matching build.

### Suggested alt text

| Panel | English | Deutsch |
| --- | --- | --- |
| 01 | The Family group shows six members and controls to preview and change its ringtone. | Die Gruppe Familie zeigt sechs Mitglieder und die Optionen zum Anhören und Ändern des Klingeltons. |
| 02 | Color-coded groups show member counts. A music note marks groups with a ringtone. | Farbige Gruppen zeigen die Mitgliederzahl. Eine Musiknote kennzeichnet Gruppen mit Klingelton. |
| 03 | Ada and Amira are selected so you can assign both to groups together. | Ada und Amira sind ausgewählt und lassen sich gemeinsam Gruppen zuordnen. |
| 04 | Searching for Friends shows contacts in that group and their other memberships. | Die Suche nach Freunde zeigt die Kontakte dieser Gruppe und ihre weiteren Gruppen. |
