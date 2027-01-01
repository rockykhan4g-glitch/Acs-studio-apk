/**
 * Standalone Node.js (v18+) Long-Polling Telegram Bot for ACS Studio APK Builds.
 * No domain or webhook needed — runs on PC, Termux, or any VPS:
 *
 *   TELEGRAM_BOT_TOKEN=xxx ALLOWED_CHAT_ID=123456 GITHUB_TOKEN=ghp_xxx \
 *   GITHUB_OWNER=yourname GITHUB_REPO=ACS-Studio node bot.mjs
 */

const {
  TELEGRAM_BOT_TOKEN,
  ALLOWED_CHAT_ID = "",
  GITHUB_TOKEN,
  GITHUB_OWNER,
  GITHUB_REPO,
  WORKFLOW_FILE = "android-apk.yml",
  DEFAULT_BRANCH = "main"
} = process.env;

if (!TELEGRAM_BOT_TOKEN || !GITHUB_TOKEN || !GITHUB_OWNER || !GITHUB_REPO) {
  console.error("Missing required env vars: TELEGRAM_BOT_TOKEN, GITHUB_TOKEN, GITHUB_OWNER, GITHUB_REPO");
  process.exit(1);
}

let offset = 0;

async function tg(method, body) {
  const res = await fetch(`https://api.telegram.org/bot${TELEGRAM_BOT_TOKEN}/${method}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body)
  });
  return res.json();
}

async function handleMessage(msg) {
  const chatId = String(msg.chat.id);
  const text = (msg.text || "").trim();
  if (!text) return;

  if (ALLOWED_CHAT_ID && chatId !== String(ALLOWED_CHAT_ID)) {
    await tg("sendMessage", { chat_id: chatId, text: "⛔ Unauthorized chat ID." });
    return;
  }

  const parts = text.split(/\s+/);
  const cmd = parts[0].toLowerCase().split("@")[0];

  if (cmd === "/start" || cmd === "/help") {
    await tg("sendMessage", {
      chat_id: chatId,
      text: "ACS Studio Builder:\n/build - Build Debug APK\n/build release - Build Release APK\n/status - Latest build status"
    });
    return;
  }

  if (cmd === "/build") {
    const mode = parts[1]?.toLowerCase() === "release" ? "release" : "debug";
    const ghUrl = `https://api.github.com/repos/${GITHUB_OWNER}/${GITHUB_REPO}/actions/workflows/${WORKFLOW_FILE}/dispatches`;
    const res = await fetch(ghUrl, {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${GITHUB_TOKEN}`,
        "Accept": "application/vnd.github+json",
        "User-Agent": "ACS-Node-Bot",
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        ref: DEFAULT_BRANCH,
        inputs: { build_type: mode, telegram_chat_id: chatId, note: "Triggered via Telegram Bot" }
      })
    });

    if (res.status === 204) {
      await tg("sendMessage", {
        chat_id: chatId,
        text: `🚀 Build triggered (${mode})! APK will arrive here when finished.`
      });
    } else {
      const err = await res.text();
      await tg("sendMessage", { chat_id: chatId, text: `❌ GitHub error ${res.status}: ${err}` });
    }
    return;
  }

  if (cmd === "/status") {
    const res = await fetch(`https://api.github.com/repos/${GITHUB_OWNER}/${GITHUB_REPO}/actions/runs?per_page=1`, {
      headers: {
        "Authorization": `Bearer ${GITHUB_TOKEN}`,
        "Accept": "application/vnd.github+json",
        "User-Agent": "ACS-Node-Bot"
      }
    });
    const data = await res.json();
    const run = data?.workflow_runs?.[0];
    await tg("sendMessage", {
      chat_id: chatId,
      text: run ? `Run #${run.run_number}: ${run.status} (${run.conclusion || "in progress"})\n${run.html_url}` : "No runs yet."
    });
  }
}

async function poll() {
  console.log("ACS Telegram Build Bot started...");
  while (true) {
    try {
      const data = await tg("getUpdates", { offset, timeout: 25 });
      if (data.ok && Array.isArray(data.result)) {
        for (const update of data.result) {
          offset = update.update_id + 1;
          if (update.message) await handleMessage(update.message);
        }
      }
    } catch (e) {
      console.error("Poll error:", e.message);
      await new Promise((r) => setTimeout(r, 3000));
    }
  }
}

poll();
