<div align="center">

<img src="web/assets/icons/logo.svg" width="84" alt="HealthSync AI logo">

# HealthSync AI

**Your health, in your language.**
A personal health and lifestyle manager built for Bangladesh. Log meals, water, workouts and sleep just by typing (or speaking) in English, বাংলা or Banglish.

![Java 17](https://img.shields.io/badge/Java-17-orange?logo=openjdk&logoColor=white)
![No frameworks](https://img.shields.io/badge/backend-plain%20Java%20HttpServer-7c3aed)
![Frontend](https://img.shields.io/badge/frontend-HTML%20%7C%20CSS%20%7C%20JS-ec4899)
![Tests](https://img.shields.io/badge/tests-41%20passing-22c55e)
![Parser accuracy](https://img.shields.io/badge/chat%20parser-97%25%20on%20golden%20corpus-0ea5e9)

<img src="docs/screenshots/login.jpg" alt="HealthSync AI login page with a live Banglish chat demo" width="100%">

</div>

---

## ✨ Highlights

- 🗣️ **Talk to it like a friend.** “2 plate bhat ar dal khailam” logs rice and dal with calories. A built-in parser and a Naive Bayes intent classifier understand English, Bangla and Banglish, with no external AI service.
- 🍛 **Made for Bangladeshi food.** A catalog of 75 desi foods (bhat, dal, bhorta, fuchka, haleem…) with portions in plates, bowls and pieces.
- 🎙️ **Voice input.** Speak in Bangla or English from the chat or the dashboard.
- 🔥 **Streaks and an activity calendar.** An 18-week heatmap that shows how consistent you are.
- 🌙 **Ramadan mode.** Sehri and Iftar countdown, water slots between Iftar and Sehri, a split calorie plan and a Sehri alarm.
- 📱 **Phone-first design.** Bottom tab bar on phones, dark mode on every page, works without internet (fonts and icons are self-hosted).
- 🔒 **Private by design.** PBKDF2 password hashing, expiring sessions, login lockout, and each account sees only its own data.

## 📸 Screenshots

<table>
  <tr>
    <td colspan="2"><img src="docs/screenshots/dashboard.jpg" alt="Dashboard with stat tiles, quick log and streak heatmap"><p align="center"><b>Dashboard:</b> daily stats, Quick log and the logging streak</p></td>
  </tr>
  <tr>
    <td width="38%"><img src="docs/screenshots/chat.jpg" alt="Chat agent logging rice and dal from a Banglish sentence"><p align="center"><b>Chat agent:</b> Banglish in, logged food out (with Undo)</p></td>
    <td><img src="docs/screenshots/progress.jpg" alt="Progress page with weight trend and calorie chart"><p align="center"><b>Progress:</b> weight trend and weekly / monthly charts</p></td>
  </tr>
  <tr>
    <td colspan="2"><img src="docs/screenshots/phones.jpg" alt="Login and dashboard on a phone in light and dark mode"><p align="center"><b>On a phone:</b> login, dashboard (light) and dashboard (dark)</p></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/signup-dark.jpg" alt="Sign-up page in dark mode"><p align="center"><b>Sign up</b> (dark mode)</p></td>
    <td><img src="docs/screenshots/nutrition-dark.jpg" alt="Nutrition page in dark mode"><p align="center"><b>Nutrition</b> (dark mode)</p></td>
  </tr>
</table>

<sub>Screenshots use a demo account with sample data.</sub>

## 🧩 Features

| Area | What you can do |
|---|---|
| **Account** | Sign up, log in, log out. Passwords hashed with PBKDF2; sessions last 7 days; 5 wrong passwords lock the account for 5 minutes |
| **Profile & goals** | Personal calorie, water and sleep goals from age, height, weight, activity and goal (Mifflin-St Jeor). Pregnancy / breastfeeding aware |
| **Nutrition** | Meal logging with macros and servings, desi food catalog, Open Food Facts search, water in cups |
| **Workout** | Weekly split, daily plan with check-offs, 800+ exercise search (online, with a built-in list as fallback), same-week catch-up tasks |
| **Sleep** | Sleep log, bedtime / wake-up schedules with alarms |
| **Progress** | Weekly and monthly charts, weight trend, a Saturday-start weekly check-in with a goal score, overwork / recovery warnings |
| **Dashboard** | Today at a glance, **Quick log** (type or speak), one-tap chips, **streak + 18-week heatmap** |
| **Chat agent** | Logs food, water, workouts and sleep; answers questions from your data; updates goals; learns new foods per account; Undo for everything |
| **Ramadan mode** | Countdown, water slots, 50/50 meal split, moderate workout guidance, Sehri alarm |
| **Interface** | Dark mode, phone bottom tab bar, voice input, works offline |

## 💬 Talk to the chat

| You type | What happens |
|---|---|
| `2 plate bhat ar dal khailam` | Logs Rice ×2 plates and Dal ×1 bowl with calories and macros |
| `aj 9 glass pani` | Adds 9 cups of water |
| `did 20 pushups` | Logs a workout |
| `kal rate 7 ghonta ghumaisi` | Logs 7 hours of sleep |
| `set my water goal to 12 cups` | Changes your goal (can be undone) |
| `How was my last 7 days?` | Summary from your own logs |
| `biriyani 1 plate 450 kcal protein 20 carbs 55 fat 18` | Teaches a new food, for your account only |
| `/help` | Examples and food-teaching instructions |

## 🚀 Run it locally

**You need:** JDK 17 or newer and Maven.

```bash
mvn compile exec:java
```

Open <http://localhost:8080>. On Windows you can also double-click `run.bat` (`./run.sh` on Linux / Mac).

Port 8080 busy? Use another one:

```bash
mvn compile exec:java -Dexec.args="8081"
```

<details>
<summary>Run without Maven</summary>

Linux / Mac:

```bash
mkdir out && javac --release 17 -d out $(find src -name "*.java") && java -cp out com.healthsync.ai.Main
```

Windows PowerShell:

```powershell
New-Item -ItemType Directory -Force out | Out-Null
javac --release 17 -encoding UTF-8 -d out (Get-ChildItem -Recurse -Filter *.java src | ForEach-Object FullName)
java -cp out com.healthsync.ai.Main 8081
```

</details>

Internet is optional. Food search uses Open Food Facts and the exercise list uses Free Exercise DB; without internet the built-in lists are used.

## ☁️ Deploy on Railway

1. Create a Railway project from this GitHub repository. Railway builds the root `Dockerfile`.
2. Add a **volume** mounted at `/app/persist` and set the variable `DATA_DIR=/app/persist`. Without it, accounts and logs are lost on every redeploy.
3. Generate a public domain and open it. Railway supplies `PORT`; the app reads it automatically.

Behind Railway's HTTPS the session cookie is automatically marked `Secure`.

## 🏗️ How it works

```mermaid
flowchart LR
    B["Browser<br/>HTML · CSS · JS"] -->|"/api/..."| A["ApiHandler"]
    B -->|"pages, css, js"| S["StaticHandler"]
    A --> SV["Services<br/>Auth · Nutrition · Workout · Sleep<br/>Progress · Goals · Ramadan"]
    A --> C["ChatService"]
    C --> MP["MessageParser"]
    MP --> N["TextNormalizer<br/>Banglish / Bangla lexicon"]
    MP --> NB["Naive Bayes<br/>intent classifier"]
    MP --> FP["FoodParser<br/>desi food catalog"]
    SV --> T["TextFileStore"]
    C --> T
    T --> D[("data/*.txt")]
    SV -.->|optional| X["Open Food Facts<br/>Free Exercise DB"]
```

- **No frameworks:** the server is Java's built-in `com.sun.net.httpserver.HttpServer`; JSON is written by a small helper in `util/`.
- **Text-file database:** one record per line, `|`-separated, every value URL-encoded so user input can never break the format. Saves go through a temporary file and an atomic move.
- **Chat pipeline:** normalize the text (spellings, numbers, units in English / Bangla / Banglish) → classify the intent → extract foods, amounts and goals → the browser applies the actions and offers Undo.

## 📁 Project structure

```
src/main/java/com/healthsync/ai/
├── Main.java            entry point (reads PORT and DATA_DIR)
├── server/              creates the HTTP server
├── web/                 ApiHandler (/api/...), StaticHandler (pages), Http helpers
├── service/             business logic: auth, goals, nutrition, workouts, sleep,
│                        progress, streaks, Ramadan, chat, parsers, classifier
├── external/            Open Food Facts and Free Exercise DB clients
├── model/               data classes (UserProfile, LoggedMeal, SleepEntry, ...)
├── storage/             TextFileStore: read / append / update / delete
└── util/                small JSON reader / writer
src/main/resources/
├── lexicon/             Banglish & Bangla vocabulary (foods, numbers, units, ...)
└── training/            intent examples for the Naive Bayes classifier
web/
├── pages/               login, signup, dashboard, nutrition, workout, sleep, progress, profile, coach
├── css/  js/            styles (incl. dark.css) and page scripts
└── assets/              self-hosted fonts, Font Awesome icons, logo
data/desi-foods.txt      read-only food catalog (user data files are created at runtime)
docs/                    data format notes and screenshots
```

## 🧪 Tests

```bash
mvn test
```

41 tests cover authentication (session expiry, lockout), file storage, food parsing, the Banglish parser, the intent classifier and the real HTTP chat endpoints. The run also prints a **golden-corpus report**: 202 real sentences, currently **97 %** parsed exactly as expected. See [`TESTING.md`](TESTING.md) for a manual browser checklist.

### Teach the chat new words
1. Add a spelling to the matching entry in `src/main/resources/lexicon/*.txt`.
2. Add an `INTENT<TAB>sentence` example to `src/main/resources/training/intents.tsv`.
3. Add the sentence and its expected result to `src/test/resources/corpus.tsv`.
4. Run `mvn test` and check the accuracy report.

## 🔐 Security

- Passwords: PBKDF2-HMAC-SHA256, 65 536 iterations, random salt; plain passwords are never stored.
- Sessions: random 192-bit tokens in an `HttpOnly`, `SameSite=Lax` cookie (`Secure` over HTTPS), expire after 7 days.
- Login lockout after 5 wrong passwords (5 minutes).
- Request bodies limited to 64 KB; path traversal blocked for static files; `nosniff` and `X-Frame-Options` headers.
- All user text is HTML-escaped before it is shown.
- `.gitignore` keeps runtime data (accounts, logs, chat history) out of git.

## 🎓 OOP concepts

| Concept | Where |
|---|---|
| Encapsulation | private fields + validated setters in `UserProfile`, `HydrationLog`, `FoodItem` |
| Abstraction / Interface | `Storable` interface used by `TextFileStore` |
| Polymorphism | `TextFileStore.append()` / `update()` accept any `Storable` (meals, sleep, workouts…) |
| Method overriding | `toString()`, `getKey()`, `toFields()` in the models |
| Method overloading | several constructors in `UserProfile`, `LoggedMeal`, `SleepEntry`, `Exercise`; metric and imperial versions in `PersonalizedCalculations` |
| Immutability | `LoggedMeal.withServings()` returns a changed copy |
| Composition | `ChatService` coordinates the parsers and the activity services; `ServiceHub` wires all services |
| Records | `AuthService.Session`, `FoodParser.FoodLog`, `ChatService.ChatResult` |
| Exception handling | `AuthException`, `IllegalArgumentException` validation, `IOException` fallbacks in `ApiHandler` |

## 🗺️ Roadmap

- [ ] Save chat actions on the server in one step (today the browser applies them one by one)
- [ ] Split `ApiHandler` into smaller route classes
- [ ] Barcode scanning for packaged food (Open Food Facts)
- [ ] Installable app (PWA) with water and Sehri reminders
- [ ] Full Bangla interface
- [ ] Optional Gemini fallback for questions the built-in parser cannot answer
- [ ] Move from text files to SQLite / PostgreSQL for many users

## 🙏 Credits

- Food data: [Open Food Facts](https://world.openfoodfacts.org/) (ODbL) and a hand-made Bangladeshi food catalog
- Exercises: [Free Exercise DB](https://github.com/yuhonas/free-exercise-db)
- Icons: [Font Awesome Free](https://fontawesome.com/) (licence in `web/assets/vendor/fontawesome/`)
- Fonts: Poppins, Montserrat and Hind Siliguri (SIL Open Font License)

> HealthSync AI gives general wellness tips only. It is not medical advice. If you have a medical condition, are pregnant or are fasting with health concerns, talk to a doctor.

<div align="center"><sub>Made with ❤️ by <a href="https://github.com/limon-06">limon-06</a></sub></div>
