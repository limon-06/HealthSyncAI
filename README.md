# HealthSync AI (Web)

A personal health and lifestyle manager. Java 17 backend (built-in `HttpServer`, no Spring Boot or runtime libraries) and an HTML/CSS/JavaScript frontend. All data is stored in `.txt` files using Java file handling.

Personalized calculations and suggestions use the user's profile and activity data.

## Run it
1. Install JDK 17+ and Maven.
2. In this folder run `mvn compile exec:java` (or double-click `run.bat` on Windows, `./run.sh` on Linux/Mac).
3. Open http://localhost:8080. If that port is already in use, run `mvn compile exec:java -Dexec.args="8081"` and open http://localhost:8081. The default port is 8080.

Without Maven (Linux/Mac): `mkdir out && javac --release 17 -d out $(find src -name "*.java") && java -cp out com.healthsync.ai.Main`

Without Maven (Windows PowerShell):
```powershell
New-Item -ItemType Directory -Force out | Out-Null
javac --release 17 -encoding UTF-8 -d out (Get-ChildItem -Recurse -Filter *.java src | ForEach-Object FullName)
java -cp out com.healthsync.ai.Main 8081
```
The port argument is optional; omit it to use 8080.

## Deploy on Railway
1. Push this project to GitHub and create a Railway project from that repository. Railway uses the root `Dockerfile`.
2. Add a Railway volume mounted at `/app/persist`, then set the service variable `DATA_DIR` to `/app/persist`. This keeps user data across redeploys; the Docker build deliberately excludes local account data.
3. Generate a public domain for the service and open it. The Java server serves both the pages and `/api` endpoints from that same domain.
4. Railway supplies `PORT`; the app reads it automatically. Check the deployment logs if the service does not become healthy.

Internet is optional. Food search uses Open Food Facts and the exercise list uses Free Exercise DB; if the internet is down, built-in lists are used.

## What's new (v2)
**Interface**
- New split-screen login and sign-up: a live Banglish chat demo and animated health rings on the left; floating-label form, password strength meter, Caps Lock warning and loading button on the right. On phones the form slides up as a sheet.
- Phone layout: a bottom tab bar (Home, Food, Workout, Sleep, Progress), a compact top bar, 2 x 2 stat tiles, and the chat button moved above the tab bar.
- Dark mode on every page (moon/sun button in the nav), remembered per browser.
- Dashboard **Quick log**: type or speak "2 plate bhat ar dal khailam" and it is logged through the chat agent (with Undo). One-tap chips for common items.
- Dashboard **logging streak** with an 18-week activity calendar (heatmap). New endpoint: `GET /api/streak`.
- **Voice input** (Bangla or English) in the chat widget and Quick log, using the browser's speech recognition.
- Friendlier empty states on the Progress page; water goal rounded to the nearest half cup.
- Fonts and icons are now self-hosted under `web/assets/`, so the site looks right without internet.

**Fixes and security**
- Fixed: any chat message containing the number 9 ("aj 9 glass pani") was rejected as a negation, because "noy/নয়" means both "nine" and "not".
- Sessions now expire after 7 days; 5 wrong passwords lock an account for 5 minutes.
- Session cookie gets `Secure` behind HTTPS (e.g. Railway) and `Max-Age`; logout cookie is `HttpOnly`.
- Request bodies are limited to 64 KB.
- Data files are saved through a temporary file and an atomic move, so a crash cannot leave a half-written file.
- Static files send `nosniff`, `X-Frame-Options` and cache headers.
- `.gitignore` now keeps `data/` (accounts, password hashes, meals) out of git. If those files were committed before, run `git rm -r --cached data` and then `git add data/desi-foods.txt`.
- New tests: `AuthServiceTest`, `TextFileStoreTest`, and a regression test for the "9" bug.

## Built-in Chat Agent
The Chat Agent runs locally with a rule-based parser and does not use Gemini or another external AI service. It can log known foods, water, workouts, and sleep; answer questions from saved activity; and set supported daily goals from chat. Chat history and taught foods are account-specific. Logged items and goal changes can be undone. Type `/help` for examples and food-teaching instructions.

## How to teach the chat
- Add a spelling or vocabulary variant to the matching canonical entry in `src/main/resources/lexicon/*.txt`.
- Add a representative `INTENT<TAB>sentence` example to `src/main/resources/training/intents.tsv`.
- Add the sentence and its expected parser result to `src/test/resources/corpus.tsv`.
- Run `mvn test` to check the parser and print the golden-corpus accuracy report.

## Features
- Sign up / log in / log out (PBKDF2 password hashing)
- Profile with personalized calorie, water and sleep goals (Mifflin-St Jeor)
- Optional Ramadan mode with manual Sehri/Iftar times, dashboard countdown, water slots, a 50/50 meal calorie split, moderate workout guidance, a Sehri alarm and coach context
- Nutrition: meal logging, macros, servings, Bangladeshi food catalog and search, hydration in cups
- Workout: weekly split, daily plan with check-offs, exercise search and optional same-week catch-up tasks
- Sleep: sleep log, bedtime / wake-up schedules with alarms (while the page is open), plus an optional Ramadan Sehri alarm
- Progress: weekly and monthly bar charts for calories, water and sleep, body-weight trend, a Saturday-start weekly check-in, and gentle overwork/recovery warnings
- Built-in Chat Agent with account-wise history, food teaching, chat-based goal updates, and undo for activity and goal changes
- Floating chat widget on logged-in pages with quick tips and food teaching
- Smart food and workout suggestions based on goal, calories, activity level and today's split

## Folders
- `src/main/java/com/healthsync/ai/` Java backend
  - `server/` creates the HTTP server
  - `web/` request handlers (`ApiHandler` for `/api/...`, `StaticHandler` for pages)
  - `service/` business logic (auth, calculations, goals, nutrition, workouts, sleep, progress, suggestions)
  - `external/` optional Open Food Facts and Free Exercise DB clients
  - `model/` data classes
  - `storage/` `.txt` file read / write / update / delete
  - `util/` small JSON reader/writer
- `web/` the whole website (pages, css, js)
- `data/` the `.txt` files that act as the database (see `docs/DATA_FORMAT.md`)
  - `desi-foods.txt` is a UTF-8, read-only catalog loaded at startup
  - `ramadan.txt` stores each user's optional Ramadan settings
  - `ramadan-water.txt` stores daily water cups by Ramadan time slot
  - `body-weights.txt` stores one weight entry per user per day and updates the current profile weight
  - `chat-history.txt`, `chat-foods.txt` and `chat-goals.txt` store account-specific chat history, taught foods and chat goal overrides

## Build progress
- [x] Step 1: server, static pages
- [x] Step 2: text-file storage and models
- [x] Step 3: signup, login, logout, dashboard shell
- [x] Step 4: profile and personalized calculations
- [x] Step 5: workouts, nutrition, hydration, sleep, progress
- [x] Step 6: smart suggestions and external APIs
- [x] Step 7: built-in Chat Agent, account-wise history, food teaching, chat goals and undo

## OOP concepts (for the viva)
| Concept | Where |
|---|---|
| Encapsulation | private fields + validated setters in `UserProfile`, `HydrationLog`, `FoodItem` |
| Abstraction / Interface | `Storable` interface used by `TextFileStore` |
| Polymorphism | `TextFileStore.append()` / `update()` accept any `Storable` (meals, sleep, workouts...) |
| Method overriding | `toString()`, `getKey()`, `toFields()` in the models |
| Method overloading | several constructors in `UserProfile`, `LoggedMeal`, `SleepEntry`, `Exercise`; metric and imperial versions in `PersonalizedCalculations` |
| Immutability | `LoggedMeal.withServings()` returns a changed copy |
| Composition | `ChatService` coordinates local message/food parsers and existing activity services |
| Records | `AuthService.Session`, `FoodParser` results |
| Exception handling | `AuthException`, `IllegalArgumentException` validation, `IOException` fallbacks in `ApiHandler` |
