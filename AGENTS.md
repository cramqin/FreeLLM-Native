# AI Agent Guidelines for FreeLLM-Native

> **Mandatory Reading for AI Agents:** This repository has evolved from `cramqin/AndroidBaseProject` into the standalone application `FreeLLM-Native`.

---

## 0. Project Role & Identity

### 0.1 Identity
- **App Name**: FreeLLM-Native
- **Package ID**: `com.cramqin.freellmnative`
- **Purpose**: A mobile-native dashboard and local Node.js proxy server for the FreeLLM API ecosystem.

### 0.2 Architecture
- **UI**: Jetpack Compose + Miuix (HyperOS design).
- **Backend**: Node.js runtime for proxying `/v1/chat/completions`.
- **Git**: Integrated JGit for model catalog updates.
- **Root**: Optional root helpers for advanced performance tracking and system-wide monitoring.

---

## 1. Development Rules

### 1.1 Maintenance
- **Do not** re-add template demo screens.
- **Do not** add unused permissions.
- **Maintain Miuix standards**: Follow the HyperOS-style UI patterns for all new features.
- **Git Hygiene**: Always use `[skip ci]` for documentation or minor UI tweaks to avoid triggering heavy Android builds unless requested.

### 1.2 The Proxy Layer
- The Node.js server is the heart of the app. Ensure any changes to the `ProotRuntime` or `NodeRuntime` are tested for persistence and memory usage.

---

## 2. Accreditation & Heritage
- This project is an alternative to the official FreeLLM API Play Store app by Tashfeen Ahmed.
- All UI work must credit Miuix/Yukonga.
- This project was inspired by the original FreeLLM API Termux guide.
