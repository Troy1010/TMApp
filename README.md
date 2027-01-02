# TMApp

A personal Kotlin/JVM desktop workspace with Material 3 task tabs, built with Compose Desktop.

## Start on Windows

Double-click **Launch TMApp - Production.vbs** to open the production build. The first launch builds it if the distribution is missing. This compilation contains the real environment module and excludes DevEnv-only modules and fake implementations.

Double-click **Launch TMApp - Development.vbs** to read the root-level **settings.devenv.txt** and launch the separate DevEnv compilation. The file uses `launchMode = "Name"`, where the name matches an entry in **DevEnvList.txt**: `Normal`, `DevEnv1`, or `DevEnv2`. DevEnv1 uses fake Gmail responses and Rover notifications; DevEnv2 uses fake Gmail responses and performs a real Rover check. Both DevEnvs use a fake stale Rover timestamp to trigger the automatic check on launch. A missing or unrecognized setting defaults to normal mode. The active DevEnv is shown in the window title. DevEnv1 does not access Gmail or launch Rover.

After editing source code, close TMApp and double-click **Rebuild TMApp.vbs**. It builds both distributions and reports success or failure. The next launch uses the updated build. JDK 17 is required for rebuilding. The scripts use JAVA_HOME or the default Android Studio JDK location. Build output is saved to %TEMP%\TMApp-build.log.

## Job Search

Job Search ranks public listings against your Android, Kotlin, Java, C#, full-stack, testing and troubleshooting background. It includes software engineering, support, QA automation, implementation and solutions roles. Relevant senior titles remain eligible.

The search covers remote US listings and selected Chicago-area locations. Local listings may require an onsite commute. Check the arrangement, state eligibility, compensation and requirements in the original posting.

The first page favors a mix of engineering and adjacent roles when suitable matches exist. Use the role and location filters or Next 3 to browse more. Fit ratings are heuristic estimates based on titles and posting text. They do not verify qualifications or predict interviews.

Sources include Himalayas and selected public Greenhouse and Lever employer boards. Results are cached for six hours in `%USERPROFILE%\.tmapp\job-cache-v2`. Reload reuses fresh cached feeds. A status message reports unavailable feeds. **Link** opens the source listing in your browser. Use **Applied** on a card to track a submitted application; the **Applied** tab lists it with the date and lets you unmark it. Applied listings are stored in `%USERPROFILE%\.tmapp\applied-job-listings.json`. Use **Ignore** to hide a listing; the **Ignored** tab lists saved listings and lets you restore them with **Unignore**. Ignored entries are stored in `%USERPROFILE%\.tmapp\ignored-job-listings.json`. TMApp does not submit applications or send your résumé to job boards.

### Gmail replies in Broad Status

Broad Status can scan Gmail for incoming messages that mention a job's company or title for listings in **Applied**. Matches are possible replies and should be reviewed in Gmail; the search may miss messages that do not mention either term or show unrelated messages that do. Scanning is read-only: TMApp does not send, modify, or delete email. Each Gmail search returns up to 10 matching messages per applied listing.

To connect Gmail:

1. In Google Cloud, create a project and enable the Gmail API.
2. Set up the Google Auth Platform for personal use, then create an OAuth client with application type **Desktop app**.
3. Copy the client ID ending in `.apps.googleusercontent.com` into Broad Status and click **Connect Gmail**.
4. Sign in to the intended account in the system browser and grant Gmail read-only access.

Google's setup guides: [OAuth for desktop apps](https://developers.google.com/identity/protocols/oauth2/native-app), [Gmail API](https://developers.google.com/workspace/gmail/api/quickstart), and [Gmail read-only scope](https://developers.google.com/workspace/gmail/api/auth/scopes).

TMApp saves the OAuth client ID and refresh token in the current Windows user's Java Preferences so it can scan again without asking you to sign in each time. **Disconnect** clears TMApp's saved refresh token. You can review or revoke the app's access from your Google Account security settings as well.

### Check a job's status with ChatGPT

Job Search has a second tab row: **Base** contains listings and filters, and **ChatGPT** contains the embedded browser. **Check status** sends a prompt for that listing and switches to ChatGPT so you can read the response yourself. Return to Base when you are ready. The prompt includes the job title, company, and public posting URL. ChatGPT's sign-in session is stored locally in `%USERPROFILE%\.tmapp\chatgpt-browser`. Sign in inside the panel the first time if needed. TMApp does not use an API key or send your résumé for this check. The Chromium runtime downloads on first use and is cached in `%USERPROFILE%\.tmapp\jcef-runtime`.

## Development

```powershell
.\gradlew.bat installDist
.\gradlew.bat installDevEnvDist
.\gradlew.bat run
```

New tabs implement the composable `TaskTab.Content()` and are registered in `Main.kt`. Shared Material 3 colors live in `BudgetValueTheme.kt`.
