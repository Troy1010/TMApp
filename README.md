# TMApp

A personal Kotlin/JVM desktop workspace with task tabs.

## Start on Windows

Double-click **Start TMApp.vbs**. The launcher builds the current application in the background and opens its window. A JDK 17 installation is required. The launcher uses JAVA_HOME or the default Android Studio JDK location.

## Job Search

The tab searches Himalayas for remote technical support, software QA and software development roles eligible for US applicants. It favors entry-level and less-senior titles, showing up to three listings. The title filter narrows the current results. Check the employer's requirements and location restrictions before applying.

Apply opens the listing on Himalayas in your browser. The app does not submit applications. Results are cached locally for six hours in `%USERPROFILE%\.tmapp` to limit API requests. Refresh reuses the cache until it expires. No résumé or personal information is sent to the job API.

Source: https://himalayas.app

## Automation

Use the Automation tab to choose an AutoHotkey executable and a trusted .ahk script. Your existing `C:\TMLocal\Coding\AutoHotkey\Keyset_TM.ahk` is an optional script choice. Launch script starts it only when you press the button. The selected paths are saved locally.

## Development

```powershell
.\gradlew.bat build
.\gradlew.bat run
```

New tabs implement `TaskTab` and are registered in `Main.kt`.
