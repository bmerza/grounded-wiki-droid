# Architecture — grounded-wiki-droid

`grounded-wiki-droid` is the Android client side project for `grounded-wiki`. It follows a clean, unidirectional data-flow architecture built around Jetpack Compose, a `ViewModel`, a local persistence layer, and dual-mode query execution (remote server or on-device ZIM).

## Module & Package Structure

```text
app/src/main/java/com/groundedwiki/app/
├── MainActivity.kt              # Single-activity entry point hosting GroundedWikiApp
├── AppSettings.kt               # Persistent user preferences (server URL, mode, ZIM path)
├── data/
│   ├── GroundedWikiApi.kt       # HTTP client for communicating with a grounded-wiki server
│   ├── Models.kt                # Request/response, citation, and health/archive data models
│   └── ChatStore.kt             # Local persistence for chat sessions and messages
├── ondevice/
│   └── OnDeviceZimEngine.kt     # Local ZIM archive reader and on-device query engine
└── ui/
    ├── ChatViewModel.kt         # State holder coordinating UI state, API calls, and ZIM queries
    ├── GroundedWikiApp.kt       # Jetpack Compose Material 3 UI screens, drawers, and dialogs
    └── theme/
        └── Theme.kt             # Material 3 color schemes and typography
```

## Data Flow

1. **UI Layer (`GroundedWikiApp.kt`)**: Observes state from `ChatViewModel` and dispatches user actions (sending a query, switching modes, managing chat history, updating settings).
2. **State & Coordination (`ChatViewModel.kt`)**:
   - Routes queries either to `GroundedWikiApi` (server mode) or `OnDeviceZimEngine` (on-device mode) based on `AppSettings`.
   - Persists conversations via `ChatStore`.
3. **Data & Engine Layer**:
   - `GroundedWikiApi` handles network communication and health checks against the `grounded-wiki` backend.
   - `OnDeviceZimEngine` manages copying/opening local `.zim` files in app storage and executing offline queries.
