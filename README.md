<p align="center"><img src="docs/banner.svg" alt="APK Keeper" width="100%"></p>

<p align="center">
<a href="https://github.com/BlazeFTL/Apk-Keeper/releases/latest"><img src="https://img.shields.io/github/v/release/BlazeFTL/Apk-Keeper?style=for-the-badge&color=6750A4" alt="Release"></a>
<a href="https://github.com/BlazeFTL/Apk-Keeper/releases"><img src="https://img.shields.io/github/downloads/BlazeFTL/Apk-Keeper/total?style=for-the-badge&color=D9604F" alt="Downloads"></a>
<a href="https://github.com/BlazeFTL/Apk-Keeper/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/BlazeFTL/Apk-Keeper/build.yml?style=for-the-badge" alt="Build"></a>
<img src="https://img.shields.io/badge/Android-11%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 11+">
</p>

<p align="center"><a href="https://github.com/BlazeFTL/Apk-Keeper/releases/latest"><b>Download the latest APK</b></a></p>

APK Keeper is a small Android app that finds every APK file on your device, shows which ones are outdated, and keeps a current backup of your apps.

## Features

| | | |
|:-:|---|---|
| <img src="docs/icons/find.svg" width="40" alt=""> | **Find** | Scans phone and SD card for APK, APKS, APKM and XAPK files. |
| <img src="docs/icons/compare.svg" width="40" alt=""> | **Compare** | Groups files by app and marks newest, older, identical and installed versions. |
| <img src="docs/icons/clean.svg" width="40" alt=""> | **Clean up** | Deletes old versions and duplicate copies after you confirm. |
| <img src="docs/icons/organize.svg" width="40" alt=""> | **Organize** | Moves files into your backup folder and its app folders. |
| <img src="docs/icons/backup.svg" width="40" alt=""> | **Back up** | Lists installed apps with no current backup and saves them, split APKs included. |
| <img src="docs/icons/update.svg" width="40" alt=""> | **Stay updated** | Checks GitHub daily or weekly for new versions. |

## Screenshots

| APK files | App groups | Settings |
|:-:|:-:|:-:|
| <img src="docs/files.png" width="250" alt="APK files"> | <img src="docs/groups.png" width="250" alt="App groups"> | <img src="docs/settings.png" width="250" alt="Settings"> |

<p align="center"><img src="docs/options.png" width="280" alt="Options"></p>

## Permissions

| Permission | Why |
|---|---|
| All files access | Find, move and delete APK files |
| Installed apps list | Compare files with installed versions and back apps up |
| Internet | Update check only |
| Notifications | Tell you about a new version |

## Install

1. Download the APK from [Releases](https://github.com/BlazeFTL/Apk-Keeper/releases/latest). The signing key is stored in this public repo, so only install APKs from this page.
2. Install it and tap **Get started**.
3. Allow **All files access**.

## Build

Open **Actions**, choose **Build APK**, then **Run workflow**.

| Option | Effect |
|---|---|
| Make a release | Publishes the APK with an auto-generated changelog |
| Bump version | v1.0.0 to v1.0.1, and v1.0.9 to v1.1.0 |
| Reduce APK size | R8, resource shrinking and image optimization |

The APK is uploaded as a direct file, not a zip. Every build uses the same key, so updates install over old versions. No secrets are needed.
