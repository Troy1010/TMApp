# TMApp

A minimal Kotlin/JVM desktop application using Swing.

## Start on Windows

Double-click **Start TMApp.vbs**. The launcher builds the app if its distribution is missing, then opens the desktop window without a console.

The launcher needs Java 17 or newer. It uses JAVA_HOME, or the Android Studio JDK at its default installation path. If neither is available, install a JDK and set JAVA_HOME.

## Development

To run or rebuild from PowerShell

```powershell
.\gradlew.bat run
.\gradlew.bat installDist
```

After changing source code, run installDist to refresh the double-clickable distribution. The Kotlin entry point is `src/main/kotlin/tmapp/Main.kt`.
