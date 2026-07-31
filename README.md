# Wallpaper Changer

An Android app that automatically rotates your device wallpaper on a schedule, using images from folders you choose on your device.

## Features

- **Multi-folder selection** — Add multiple image folders as wallpaper sources. Duplicate images (same URI or same name + size) are automatically skipped.
- **Fast scanning** — Reads directly from the system `MediaStore` index instead of hashing files one by one, so scanning thousands of images is near-instant.
- **Automatic rotation** — Change the wallpaper on a schedule in the background via `WorkManager`.
- **Manual change** — Tap "Change now" to switch to the next wallpaper immediately.
- **Gallery view** — Browse all source images in a grid; the current wallpaper is highlighted.
- **History** — Review the last 100 wallpapers that were applied.
- **Recycle bin** — Deleted images are soft-deleted (moved to the recycle bin) and can be restored or permanently deleted. Permanent deletion uses the system delete dialog (`MediaStore.createDeleteRequest`) for scoped-storage compliance.
- **Folder manager** — A dedicated screen to add/reset folders, enter edit mode via long-press for multi-select delete, and swipe an item to reveal a delete button.
- **Preview** — Full-screen zoomable preview with set-as-wallpaper, delete, download, and restore actions.
- **Localization** — English, Chinese, and Japanese.
- **Theming** — Light / dark / follow-system.

## Requirements

- Android 7.0 (API 24) or higher
- Storage / photo permission (`READ_MEDIA_IMAGES` on Android 13+, otherwise `READ_EXTERNAL_STORAGE`)

## Tech Stack

- Java, `minSdk` 24 / `targetSdk` 34
- AndroidX AppCompat, RecyclerView, ViewPager2, WorkManager
- Material Components
- `MediaStore` for image access, SQLite for the local image database

## Build

```bash
./gradlew :app:assembleDebug
```

Install on a connected device:

```bash
./gradlew :app:installDebug
```

## Usage

1. Open the app and grant photo access when prompted.
2. Tap **Wallpaper Folder** to open the folder manager, then **Add** one or more folders.
3. The app scans the folders and sets the first wallpaper automatically.
4. Enable auto-rotation with the switch, or tap **Change now** to switch manually.

## Privacy

See the online [Privacy Policy](https://xiang-tai-duo.github.io/wallpaper_android/) (also bundled in the app under About → Privacy).

## License

This project is licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE) for details.
