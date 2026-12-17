# grounded-wiki-droid

An Android companion client for **grounded-wiki**, built with Jetpack Compose and Material 3. It supports both connecting to a running Grounded Wiki server and querying local ZIM archives directly on-device.

## Features

- **Server Mode**: Connect to a running `grounded-wiki` server for verbatim, citation-backed answers.
- **On-Device Mode**: Select and query a local `.zim` archive directly on your Android device via `OnDeviceZimEngine`.
- **Chat History**: Persistent local chat sessions managed by `ChatStore`.
- **Material 3 UI**: Modern Jetpack Compose interface with light/dark theme support.

## Screenshots

![Main Screen](docs/screenshots/screen_main.png)

## Documentation

- [Architecture Overview](docs/ARCHITECTURE.md)

## Building

Open the `android/` directory in Android Studio or build from the command line:

```bash
./gradlew assembleDebug
```

## License

Copyright © 2026 Bogdan Merza.

This project is licensed under the GNU General Public License v3.0 — see the [LICENSE](LICENSE) file for details.
