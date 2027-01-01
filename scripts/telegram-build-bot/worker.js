/**
 * Cloudflare Worker Telegram Bot for triggering ACS Studio GitHub Actions APK builds.
 *
 * Environment Variables (set in Cloudflare Worker Settings -> Variables & Secrets):
 * - TELEGRAM_BOT_TOKEN : Bot token from @BotFather
 * - ALLOWED_CHAT_ID    : Your numeric Telegram user/chat ID (from @userinfobot)
 * - GITHUB_TOKEN       : GitHub Personal Access Token with 'repo' + 'workflow' scope
 * - GITHUB_OWNER       : Your GitHub username/org
 * - GITHUB_REPO        : Repository name (e.g. ACS-Studio)
 * - WORKFLOW_FILE      : Optional, defaults to "android-apk.yml"
 * - DEFAULT_BRANCH     : Optional, defaults to "main"
 */

export default {
  async fetch(request, env) {
    if (request.method !== "POST") {
      return new Response("ACS Studio Telegram Build Bot is running.", { status: 200 });
    }

    let update;
    try {
      update = await request.json();
    } catch {
      return new Response("Invalid JSON", { status: 400 });
    }

    const message = update?.message;
    const chatId = message?.chat?.id ? String(message.chat.id) : null;
    const text = (message?.text || "").trim();
    if (!chatId || !text) {
      return new Response("OK", { status: 200 });
    }

    if (env.ALLOWED_CHAT_ID && chatId !== String(env.ALLOWED_CHAT_ID)) {
      await sendTelegram(env.TELEGRAM_BOT_TOKEN, chatId, "⛔ Unauthorized chat ID.");
      return new Response("OK", { status: 200 });
    }

    const parts = text.split(/\s+/);
    const cmd = parts[0].toLowerCase().split("@")[0];

    if (cmd === "/start" || cmd === "/help") {
      await sendTelegram(
        env.TELEGRAM_BOT_TOKEN,
        chatId,
        "🤖 *ACS Studio APK Builder Bot*\n\n" +
          "Commands:\n" +
          "• `/build` — Build Debug APK on GitHub Actions & send here\n" +
          "• `/build release` — Build Release APK (requires release secrets)\n" +
          "• `/status` — Check latest workflow run status",
        "Markdown"
      );
      return new Response("OK", { status: 200 });
    }

    if (cmd === "/build") {
      const mode = parts[1]?.toLowerCase() === "release" ? "release" : "debug";
      const note = parts.slice(mode === "release" ? 2 : 1).join(" ");
      const workflow = env.WORKFLOW_FILE || "android-apk.yml";
      const ref = env.DEFAULT_BRANCH || "main";

      const ghUrl = `https://api.github.com/repos/${env.GITHUB_OWNER}/${env.GITHUB_REPO}/actions/workflows/${workflow}/dispatches`;
      const ghRes = await fetch(ghUrl, {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${env.GITHUB_TOKEN}`,
          "Accept": "application/vnd.github+json",
          "User-Agent": "ACS-Telegram-Bot",
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          ref,
          inputs: {
            build_type: mode,
            telegram_chat_id: chatId,
            note: note || "Triggered from Telegram"
          }
        })
      });

      if (ghRes.status === 204) {
        await sendTelegram(
          env.TELEGRAM_BOT_TOKEN,
          chatId,
          `🚀 *APK Build Started!*\nVariant: \`${mode}\`\nBranch: \`${ref}\`\n\nI will send the signed .apk file here once GitHub Actions finishes (~1–2 min).`,
          "Markdown"
        );
      } else {
        const errBody = await ghRes.text();
        await sendTelegram(
          env.TELEGRAM_BOT_TOKEN,
          chatId,
          `❌ Failed to start build (HTTP ${ghRes.status}):\n${errBody.slice(0, 300)}`
        );
      }
      return new Response("OK", { status: 200 });
    }

    if (cmd === "/status") {
      const runsUrl = `https://api.github.com/repos/${env.GITHUB_OWNER}/${env.GITHUB_REPO}/actions/runs?per_page=1`;
      const res = await fetch(runsUrl, {
        headers: {
          "Authorization": `Bearer ${env.GITHUB_TOKEN}`,
          "Accept": "application/vnd.github+json",
          "User-Agent": "ACS-Telegram-Bot"
        }
      });
      if (!res.ok) {
        await sendTelegram(env.TELEGRAM_BOT_TOKEN, chatId, `❌ GitHub API error: HTTP ${res.status}`);
        return new Response("OK", { status: 200 });
      }
      const data = await res.json();
      const latest = data?.workflow_runs?.[0];
      if (!latest) {
        await sendTelegram(env.TELEGRAM_BOT_TOKEN, chatId, "No workflow runs found yet.");
      } else {
        await sendTelegram(
          env.TELEGRAM_BOT_TOKEN,
          chatId,
          `📊 *Latest Build Status*\n` +
            `• Status: \`${latest.status}\`\n` +
            `• Result: \`${latest.conclusion || "running"}\`\n` +
            `• Run #${latest.run_number}\n` +
            `🔗 ${latest.html_url}`,
          "Markdown"
        );
      }
      return new Response("OK", { status: 200 });
    }

    return new Response("OK", { status: 200 });
  }
};

async function sendTelegram(token, chatId, text, parseMode) {
  const payload = { chat_id: chatId, text };
  if (parseMode) payload.parse_mode = parseMode;
  await fetch(`https://api.telegram.org/bot${token}/sendMessage`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload)
  });
}
