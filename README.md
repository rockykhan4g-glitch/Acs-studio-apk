# ACS Studio — Android Code Studio

Mobile-first Android IDE & APK Builder with Bangla + English UI, HTML to APK, ZIP to APK, Git HTTPS cloning, Code Editor, and Interactive Terminal.

---

## 1. GitHub Actions APK Build (Zero-Error Setup)

This repository includes a pre-configured workflow at `.github/workflows/android-apk.yml` that:
- Uses **JDK 21** + **Gradle 9.3.1**
- Automatically restores `debug.keystore` from `debug.keystore.base64`
- Accepts Android SDK licenses
- Runs unit tests (`ExampleUnitTest`)
- Builds `ACS-Studio-debug-<run>.apk` (or `release` if release keystore secrets are added)
- Uploads the APK to **GitHub Actions → Artifacts**
- Sends the `.apk` directly to your **Telegram** chat if Telegram secrets are set

### How to Push to GitHub from AI Studio
1. Click the **Settings / Export menu → Push to GitHub** in Google AI Studio (or download ZIP and push to your repo).
2. Open your repository on GitHub → **Actions** tab.
3. The workflow runs automatically on every push to `main` / `master`, or click **Run workflow** manually.

---

## 2. Receive & Build APKs via Telegram (বাংলা + English)

### ধাপ ১: Telegram Bot তৈরি ও Secret যোগ করা
1. Telegram-এ **@BotFather** কে `/newbot` পাঠিয়ে একটি Bot Token নিন।
2. **@userinfobot** থেকে আপনার numeric `Chat ID` নিন।
3. আপনার GitHub Repository-তে যান: **Settings → Secrets and variables → Actions → New repository secret**:
   - `TELEGRAM_BOT_TOKEN` = আপনার BotFather টোকেন
   - `TELEGRAM_CHAT_ID` = আপনার Chat ID
4. এখন থেকে প্রতিবার GitHub-এ push করলে বা Actions চালালে **সরাসরি Telegram-এ APK ফাইল চলে যাবে!**

### ধাপ ২: সরাসরি Telegram থেকে `/build` কমান্ড দিয়ে APK তৈরি করা
আপনি চাইলে `scripts/telegram-build-bot/worker.js` (ফ্রি Cloudflare Worker) অথবা `scripts/telegram-build-bot/bot.mjs` (Node.js / Termux) ব্যবহার করে Telegram থেকেই `/build` বা `/build release` লিখে GitHub Actions ট্রিগার করতে পারবেন।

#### Optional Release Signing Secrets
If you want `release` builds signed with your upload keystore, add these GitHub Secrets:
- `RELEASE_KEYSTORE_BASE64` (base64 of your `.jks` file)
- `STORE_PASSWORD`
- `KEY_PASSWORD`
