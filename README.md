# TMApp

A personal Kotlin/JVM desktop workspace with Material 3 task tabs, built with Compose Desktop.

## Start on Windows

Double-click **Start TMApp.vbs** to open the existing build immediately. The first launch builds the app if the distribution is missing.

After editing source code, close TMApp and double-click **Rebuild TMApp.vbs**. It runs Gradle and reports success or failure. The next launch uses the updated build. JDK 17 is required for rebuilding. The scripts use JAVA_HOME or the default Android Studio JDK location. Build output is saved to %TEMP%\TMApp-build.log.

## Job Search

Job Search ranks public listings against your Android, Kotlin, Java, C#, full-stack, testing and troubleshooting background. It includes software engineering, support, QA automation, implementation and solutions roles. Relevant senior titles remain eligible.

The search covers remote US listings and selected Chicago-area locations. Local listings may require an onsite commute. Check the arrangement, state eligibility, compensation and requirements in the original posting.

The first page favors a mix of engineering and adjacent roles when suitable matches exist. Use the role and location filters or Next 3 to browse more. Fit ratings are heuristic estimates based on titles and posting text. They do not verify qualifications or predict interviews.

Sources include Himalayas and selected public Greenhouse and Lever employer boards. Results are cached for six hours in `%USERPROFILE%\.tmapp\job-cache-v2`. Reload reuses fresh cached feeds. A status message reports unavailable feeds. Use **Ignore** to hide a listing. The **Ignored** tab lists saved listings and lets you restore them with **Unignore**; entries are stored in `%USERPROFILE%\.tmapp\ignored-job-listings.json`. Apply opens the source listing in your browser. TMApp does not submit applications or send your résumé to job boards.

### Check a job's status with ChatGPT

Job Search has a second tab row: **Base** contains listings and filters, and **ChatGPT** contains the embedded browser. **Check status** sends a prompt for that listing and switches to ChatGPT so you can read the response yourself. Return to Base when you are ready. The prompt includes the job title, company, and public posting URL. ChatGPT's sign-in session is stored locally in `%USERPROFILE%\.tmapp\chatgpt-browser`. Sign in inside the panel the first time if needed. TMApp does not use an API key or send your résumé for this check. The Chromium runtime downloads on first use and is cached in `%USERPROFILE%\.tmapp\jcef-runtime`.

## Automation

Use the Automation tab to choose an AutoHotkey executable and a trusted .ahk script. Your existing `C:\TMLocal\Coding\AutoHotkey\Keyset_TM.ahk` is an optional script choice. Launch script starts it only when you press the button. The selected paths are saved locally.

## Development

```powershell
.\gradlew.bat build
.\gradlew.bat run
```

New tabs implement the composable `TaskTab.Content()` and are registered in `Main.kt`. Shared Material 3 colors live in `BudgetValueTheme.kt`.
