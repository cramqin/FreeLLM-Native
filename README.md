# FreeLLM-Native (Android)

**A mobile-native dashboard and local Node.js proxy for the FreeLLM API ecosystem.**

[FreeLLM-Native](https://github.com/cramqin/FreeLLM-Native) bridges 10.1 billion free tokens per month directly to your Android device. It replaces the complex, manual terminal management of the original [Android/Termux installation guide](https://github.com/tashfeenahmed/freellmapi/blob/main/docs/en/install/02-android-termux.md) with a high-performance, native application.

> **Alternative Version**: This is an independent, community-driven native app. It is designed as an advanced alternative to the [official Play Store version](https://play.google.com/store/apps/details?id=co.freellmapi.app) by [Tashfeen Ahmed](https://github.com/tashfeenahmed), offering deep technical control and a built-in Node.js backend.

| Dashboard | Server Logs | Providers & Models |
| :---: | :---: | :---: |
| <img src="docs/screenshots/a7c0191f.jpg" width="280" /> | <img src="docs/screenshots/2a0bba4e.jpg" width="280" /> | <img src="docs/screenshots/59f844f2.jpg" width="280" /> |

| Model History | Analytics | Settings | Dashboard (Live) |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/209a8128.jpg" width="280" /> | <img src="docs/screenshots/20e37b89.jpg" width="280" /> | <img src="docs/screenshots/ec903d08.jpg" width="280" /> | <img src="docs/screenshots/a491af5c.jpg" width="280" /> |

## 📱 Features

- **Native Dashboard**: Fluid, HyperOS-inspired UI built with the [Miuix](https://github.com/compose-miuix-ui/miuix) framework for monitoring server health and model availability.
- **Universal Desktop Bridge**: The built-in Vite dashboard (`http://localhost:5173`) is network-accessible. Manage your phone's LLM proxy from any PC browser on the same Wi-Fi.
- **Integrated Node.js Backend**: Handles OpenAI-compatible `/v1/chat/completions` requests locally with low latency and native process isolation.
- **Built-in Git Versioning**: Seamlessly update the model catalog or rollback to previous versions using integrated JGit—no external terminal required.
- **System-wide Monitor**: A persistent floating window keeps server logs and status visible while you use other AI clients or coding agents.

## 🛠️ Why this Manager?

This project was inspired by the need for a "zero-PC" workflow for [FreeLLM API](https://github.com/tashfeenahmed/freellmapi). It automates the lifecycle of the proxy server:
1. **Automation**: No more manual `npm install` or `git pull` in a tiny terminal. 
2. **Visibility**: Real-time p50/p95 latency and token analytics built into the app.
3. **Stability**: Runs as a managed Android service, reducing the risk of the OS killing the backend process.

## 🏛️ Credits

- **Original Logic**: [Tashfeen Ahmed](https://github.com/tashfeenahmed) for the FreeLLM API core and the 1,300+ model catalog.
- **UI Framework**: [Yukonga (YuKongA)](https://github.com/YuKongA) for the stunning [Miuix](https://github.com/compose-miuix-ui/miuix) Compose library.
- **Environment**: [AndroidHarness](https://github.com/Sanuu7/AndroidHarness) for the mobile-native development and build stack.

## ⚖️ License

Licensed under the **MIT License**. Consistently permissive with the original FreeLLM API project.
