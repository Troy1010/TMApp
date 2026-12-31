# TMApp

A personal Kotlin/JVM desktop workspace with Material 3 task tabs, built with Compose Desktop.

## Start on Windows

Double-click **Start TMApp.vbs** to open the existing build immediately. The first launch builds the app if the distribution is missing.

After editing source code, close TMApp and double-click **Rebuild TMApp.vbs**. It runs Gradle and reports success or failure. The next launch uses the updated build. JDK 17 is required for rebuilding. The scripts use JAVA_HOME or the default Android Studio JDK location. Build output is saved to %TEMP%\TMApp-build.log.

## Job Search

Job Search ranks public listings against your Android, Kotlin, Java, C#, full-stack, testing and troubleshooting background. It includes software engineering, support, QA automation, implementation and solutions roles. Relevant senior titles remain eligible.

The search covers remote US listings and selected Chicago-area locations. Local listings may require an onsite commute. Check the arrangement, state eligibility, compensation and requirements in the original posting.

The first page favors a mix of engineering and adjacent roles when suitable matches exist. Use the role and location filters or Next 3 to browse more. Fit ratings are heuristic estimates based on titles and posting text. They do not verify qualifications or predict interviews.

Sources include Himalayas and selected public Greenhouse and Lever employer boards. Results are cached for six hours in `%USERPROFILE%\.tmapp\job-cache-v2`. Reload reuses fresh cached feeds. A status message reports unavailable feeds. Apply opens the source listing in your browser. TMApp does not submit applications or send your résumé to job boards.

### Check a job's status with ChatGPT

Select **Check status** on a listing to ask the OpenAI Responses API to verify it with web search. TMApp sends the job title, company name, and public posting URL. A confirmed closed listing is removed from the current results. Uncertain results remain visible.

Set `OPENAI_API_KEY` in your Windows user environment, then restart TMApp. Keep the key out of source files and version control. OpenAI API usage is billed separately from a ChatGPT subscription.

## Automation

Use the Automation tab to choose an AutoHotkey executable and a trusted .ahk script. Your existing `C:\TMLocal\Coding\AutoHotkey\Keyset_TM.ahk` is an optional script choice. Launch script starts it only when you press the button. The selected paths are saved locally.

## Development

```powershell
.\gradlew.bat build
.\gradlew.bat run
```

New tabs implement the composable `TaskTab.Content()` and are registered in `Main.kt`. Shared Material 3 colors live in `BudgetValueTheme.kt`.


