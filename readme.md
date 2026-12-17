<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/horizontal-white.svg">
    <img src="docs/brand/horizontal.svg" alt="Contact Grouper" width="460">
  </picture>
</p>

Contact Grouper is an Android app for organizing device contacts into groups and assigning a ringtone to each group. It works directly with Android's contacts provider, so group memberships and ringtone changes are reflected in the system contacts database.

## Features

- Search by contact details or group name. Filter the list to show grouped or ungrouped contacts.
- Create local groups or import groups already stored on the device.
- Rename groups and choose their colors. Names sync to linked groups in Android Contacts. Colors stay in Contact Grouper.
- Add members from a group or assign multiple contacts from the contacts list.
- Undo membership changes from either bulk action, including the original ringtone order.
- Add or remove group memberships from a contact's detail screen.
- Preview a ringtone for up to five seconds before applying it to a group.
- Sync device-group changes manually or automatically.
- Use English or German UI text.

When a contact belongs to several groups, the newest assigned group with a ringtone takes precedence. If that group has no ringtone, Contact Grouper falls back through older memberships until it finds one.

## Privacy and permissions

Contact Grouper processes contact, group, and ringtone data locally on the device. It requires Android's read and write contacts permissions to display contacts and update group memberships and ringtone settings. The app does not request internet access.

See the [privacy policy](docs/privacy-policy.md) for details.

## Requirements

- Android 10 (API 29) or newer
- JDK 17 for local development
- Android SDK 37.2

## Build and test

Clone the repository and run the Gradle wrapper from its root:

```bash
./gradlew :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`.

Run the JVM tests and static analysis with:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug
```

Instrumentation tests require a connected device or emulator:

```bash
./gradlew :app:connectedDebugAndroidTest
```

GitHub Actions runs unit tests, lint, and a debug build for pushes and pull requests targeting `main`.

## Demo contacts on Android

Install the debug APK on the emulator, then use its Device panel command to open the seeder.

```bash
agent-device open de.drvlabs.contactgrouper contactgrouper://seed-demo-contacts
```

Tap **Seed demo contacts**, then **Open Contact Grouper**. The fixtures live in Android Contacts, so both apps can see them. They include contacts with multiple group memberships and contacts without a group. Running the seeder again skips contacts it already added.

## Branding

[Logo files and usage guide](docs/brand/README.md) · [Google Play icon](app/src/main/ic_launcher-playstore.png)

## Google Play screenshots

Run `./scripts/play/screenshots.sh` to regenerate the English and German phone and tablet PNGs.
The [screenshot guide](docs/play/README.md) includes previews, fixture details and suggested alt text.
The renderer runs on the JVM without an emulator.

## Release builds

Release builds require a local signing configuration. Copy `keystore.properties.example` to `keystore.properties`, fill in the signing values, and keep both the properties file and keystore out of version control.

The manual **Publish Play release** GitHub workflow can test, sign, and upload an update to
internal testing. It never publishes on pushes to `main`. See the [release guide](docs/release.md)
for publishing, credentials, release history, and removal instructions.

## Project structure

```text
app/src/main/java/de/drvlabs/contactgrouper/
├── contacts/    Contact queries, list state, and contact details
├── groups/      Group storage, device sync, memberships, and ringtones
├── permission/  Contacts permission state
├── search/      Shared search UI and filtering
├── settings/    Persistent app settings
└── ui/theme/    Compose theme
```

The app is written in Kotlin using Jetpack Compose, Room, Navigation Compose, and Coil.
