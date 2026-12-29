# StreamForge Multiplatform

<p align="center">
  <img src="desktopApp/src/desktopMain/resources/streamforge-logo.png" alt="StreamForge Logo" width="150">
</p>

<p align="center">
  <strong>The Ultimate Desktop & Mobile Companion for Authorized Playback Sources.</strong>
</p>

<p align="center">
  <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-Multiplatform-blue.svg?logo=kotlin" alt="Kotlin Multiplatform"></a>
  <a href="https://www.jetbrains.com/lp/compose-multiplatform/"><img src="https://img.shields.io/badge/Compose-Multiplatform-orange.svg?logo=jetpackcompose" alt="Compose Multiplatform"></a>
  <a href="https://github.com/Ludix45/StreamForge_Multiplatform/releases/latest"><img src="https://img.shields.io/github/v/release/Ludix45/StreamForge_Multiplatform" alt="Latest Stable Version"></a>
  <img src="https://img.shields.io/badge/JDK-21-red.svg" alt="JDK 21">
</p>

---

## 🚀 Overview

**StreamForge** is a modern, cross-platform media solution designed to aggregate and stream content from various authorized sources. Built with **Kotlin Multiplatform** and **Compose Multiplatform**, it provides a seamless and consistent experience across Windows, macOS, Linux, Android, Android TV, and LG webOS.

StreamForge leverages advanced scraping technology and a robust playback engine (LibVLC) to deliver high-quality HLS/DASH streams in a clean, Material 3 interface.

### 📥 Download

<!-- START_RELEASE_MSI -->
[![Download Windows Installer](https://img.shields.io/badge/Download-Windows%20.MSI-0078D4?style=for-the-badge&logo=windows&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/StreamForge-Desktop-1.4.6.msi)
<!-- END_RELEASE_MSI -->

<!-- START_RELEASE_DMG -->
[![Download macOS DMG](https://img.shields.io/badge/Download-macOS%20.DMG-000000?style=for-the-badge&logo=apple&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/StreamForge-Desktop-1.4.6.dmg)
<!-- END_RELEASE_DMG -->

<!-- START_RELEASE_APK -->
[![Download Android APK](https://img.shields.io/badge/Download-Android%20.APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/StreamForge-Android-1.4.6.apk)
<!-- END_RELEASE_APK -->

<!-- START_RELEASE_TV_APK -->
[![Download Android TV APK](https://img.shields.io/badge/Download-Android%20TV%20.APK-3DDC84?style=for-the-badge&logo=androidtv&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/StreamForge-TV-1.0.5.apk)
<!-- END_RELEASE_TV_APK -->

<!-- START_RELEASE_DEB -->
[![Download Linux DEB](https://img.shields.io/badge/Download-Linux%20.DEB-A81D33?style=for-the-badge&logo=debian&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/StreamForge-Desktop-1.4.6.deb)
<!-- END_RELEASE_DEB -->

<!-- START_RELEASE_RPM -->
[![Download Linux RPM](https://img.shields.io/badge/Download-Linux%20.RPM-EE0000?style=for-the-badge&logo=redhat&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/StreamForge-Desktop-1.4.6.rpm)
<!-- END_RELEASE_RPM -->

<!-- START_RELEASE_ARCH -->
[![Download Arch Linux Package](https://img.shields.io/badge/Download-Arch%20.pkg.tar.zst-1793D1?style=for-the-badge&logo=archlinux&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/StreamForge-Desktop-1.4.6.pkg.tar.zst)
<!-- END_RELEASE_ARCH -->

<!-- START_RELEASE_WEBOS -->
[![Download LG webOS IPK](https://img.shields.io/badge/Download-LG%20webOS%20.IPK-A50034?style=for-the-badge&logo=lg&logoColor=white)](https://github.com/Ludix45/StreamForge_Multiplatform/releases/download/1.4.6/com.streamforge.webos_1.0.5_all.ipk)
<!-- END_RELEASE_WEBOS -->

<!-- START_LINUX_QUICK_INSTALL -->
**Linux quick install:** `sudo apt install ./StreamForge-Desktop-1.4.6.deb` (Debian/Ubuntu), `sudo dnf install ./StreamForge-Desktop-1.4.6.rpm` (Fedora/RHEL/openSUSE), `sudo pacman -U StreamForge-Desktop-1.4.6.pkg.tar.zst` (Arch/Manjaro).
<!-- END_LINUX_QUICK_INSTALL -->

*All downloads are also available on the [Releases](https://github.com/Ludix45/StreamForge_Multiplatform/releases) page.*

---

## ✨ Key Features

- **🔍 Unified Multi-Provider Search**: Scrapes and aggregates results from multiple providers including StreamingCommunity, AnimeUnity, AnimeWorld, EuroStreaming, and Cinezo.
- **📈 Smart Ranking**: Integrated scoring system that prioritizes the most relevant search results.
- **📽️ Professional Playback**: Embedded media player powered by LibVLC/vlcj for maximum stability and format support (HLS/DASH).
- **🏷️ Metadata Enrichment**: Fetches posters, summaries, seasons, episodes and trending rows from the **public keyless Cinemeta catalog** — no TMDB API key needed.
- **🔐 Advanced Decryption**: Custom-built handlers for AES-CBC, PBKDF2, and XOR protected streaming payloads.
- **📱 Responsive UI**: A beautiful Material 3 interface that adapts perfectly to both desktop windows and mobile screens.
- **🌐 Dual Language Support**: Optimized for both Italian and English sources.

---

## 🛠️ Tech Stack

- **Language**: Kotlin 2.2.x
- **UI Framework**: Compose Multiplatform (Desktop & Android)
- **Networking**: OkHttp (with DNS-over-HTTPS), Ktor Client
- **Parsing**: Jsoup, Kotlinx Serialization
- **Media Engine**: LibVLC / VLCJ / JNA
- **Concurrency**: Kotlin Coroutines
- **Build System**: Gradle Kotlin DSL

---

## 📂 Project Structure

```text
├── app/             # Android-specific implementation & UI
├── desktopApp/      # Desktop-specific entry point & packaging (Windows, Mac, Linux)
├── shared/          # Common business logic, models, and shared UI components
└── gradle/          # Dependency management (Version Catalogs)
```

---

## 🏗️ Building from Source

### Prerequisites
- **JDK 21** (Required for Skiko rendering and compatibility)
- **Android Studio** (or IntelliJ IDEA)

### Desktop App
To build and package the desktop application:

```bash
# Windows MSI
./gradlew :desktopApp:packageMsi

# Linux DEB / RPM
./gradlew :desktopApp:packageDeb :desktopApp:packageRpm

# Linux Arch package (.pkg.tar.zst) via container
./gradlew :desktopApp:createDistributable

# macOS DMG
./gradlew :desktopApp:packageDmg
```

### Android App
To build the Android APK:

```bash
./gradlew :app:assembleRelease
```

---

## ⚙️ Configuration

No API keys are required for the catalog or playback: StreamForge uses the public keyless Cinemeta catalog. Copy `.env.example` to `.env` only if you want to configure optional services:

- `SENTRY_DSN`: Optional error reporting.
- `UPDATE_CHANNEL`: Optional update channel (`stable` or `test`).

---

## 🤝 Contributing

Contributions are welcome! If you'd like to improve the scrapers, the UI, or add new providers, please:
1. Fork the repository.
2. Create a feature branch.
3. Submit a Pull Request.

---

## ⚖️ Disclaimer

StreamForge is a tool designed to aggregate links from public sites. It does not host any media content. Users are responsible for ensuring they have the legal right to access the content they view through this application. Use responsibly and in accordance with your local laws.

---

## 📄 License

This project is licensed under the **MIT License** - see the [LICENSE](LICENSE) file for details.

---

<p align="center">
  Developed with ❤️ by <a href="https://github.com/Ludix45">Ludix45</a>
</p>
