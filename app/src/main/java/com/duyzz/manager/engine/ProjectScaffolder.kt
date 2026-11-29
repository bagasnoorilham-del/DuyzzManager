package com.duyzz.manager.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class ProjectTemplate(val title: String, val defaultFolder: String) {
    TELEGRAM_TELEGRAF("Bot Telegram Node.js (Telegraf)", "telegram-bot-telegraf"),
    TELEGRAM_GRAMMY("Bot Telegram Node.js (grammY)", "telegram-bot-grammy"),
    WHATSAPP_BAILEYS("Bot WhatsApp (@whiskeysockets/baileys)", "whatsapp-bot-baileys"),
    WEB_TAILWIND("Web App (HTML + Tailwind + JS)", "web-app-duyzz"),
    CONFIG_JS("Template config.js", "config-project"),
    ROBLOX_LUAU("Script Luau Roblox", "roblox-luau-script")
}

object ProjectScaffolder {

    suspend fun createProject(parentDir: File, template: ProjectTemplate, folderName: String): OperationResult =
        withContext(Dispatchers.IO) {
            try {
                val targetDir = File(parentDir, folderName)
                if (!targetDir.exists() && !targetDir.mkdirs()) {
                    return@withContext OperationResult.Error("Gagal membuat folder project '$folderName'.")
                }
                when (template) {
                    ProjectTemplate.TELEGRAM_TELEGRAF -> {
                        File(targetDir, "package.json").writeText(
                            "{\n  \"name\": \"$folderName\",\n  \"version\": \"1.0.0\",\n  \"main\": \"index.js\",\n  \"dependencies\": {\n    \"telegraf\": \"^4.16.3\"\n  }\n}\n"
                        )
                        File(targetDir, "config.js").writeText(
                            "module.exports = {\n  BOT_TOKEN: process.env.BOT_TOKEN || 'ISI_TOKEN_BOT_DISINI',\n  OWNER_ID: 123456789\n};\n"
                        )
                        File(targetDir, "index.js").writeText(
                            "const { Telegraf } = require('telegraf');\nconst config = require('./config');\n\nconst bot = new Telegraf(config.BOT_TOKEN);\n\nbot.start((ctx) => ctx.reply('Halo dari Duyzz Manager Bot!'));\nbot.command('ping', (ctx) => ctx.reply('Pong!'));\n\nbot.launch().then(() => console.log('Bot Telegraf aktif!'));\n"
                        )
                    }
                    ProjectTemplate.TELEGRAM_GRAMMY -> {
                        File(targetDir, "package.json").writeText(
                            "{\n  \"name\": \"$folderName\",\n  \"version\": \"1.0.0\",\n  \"main\": \"bot.js\",\n  \"dependencies\": {\n    \"grammy\": \"^1.29.0\"\n  }\n}\n"
                        )
                        File(targetDir, "bot.js").writeText(
                            "const { Bot } = require('grammy');\nconst bot = new Bot(process.env.BOT_TOKEN || 'ISI_TOKEN_BOT_DISINI');\n\nbot.command('start', (ctx) => ctx.reply('Bot grammY aktif!'));\nbot.on('message:text', (ctx) => ctx.reply('Echo: ' + ctx.message.text));\n\nbot.start();\n"
                        )
                    }
                    ProjectTemplate.WHATSAPP_BAILEYS -> {
                        File(targetDir, "package.json").writeText(
                            "{\n  \"name\": \"$folderName\",\n  \"version\": \"1.0.0\",\n  \"main\": \"index.js\",\n  \"dependencies\": {\n    \"@whiskeysockets/baileys\": \"^6.7.0\",\n    \"pino\": \"^9.0.0\"\n  }\n}\n"
                        )
                        File(targetDir, "index.js").writeText(
                            "const { default: makeWASocket, useMultiFileAuthState } = require('@whiskeysockets/baileys');\nconst pino = require('pino');\n\nasync function startBot() {\n  const { state, saveCreds } = await useMultiFileAuthState('./session');\n  const sock = makeWASocket({ auth: state, logger: pino({ level: 'silent' }) });\n  sock.ev.on('creds.update', saveCreds);\n  sock.ev.on('messages.upsert', async ({ messages }) => {\n    const m = messages[0];\n    if (!m.message || m.key.fromMe) return;\n    await sock.sendMessage(m.key.remoteJid, { text: 'Halo dari Duyzz WA Bot!' });\n  });\n}\n\nstartBot();\n"
                        )
                    }
                    ProjectTemplate.WEB_TAILWIND -> {
                        File(targetDir, "index.html").writeText(
                            "<!DOCTYPE html>\n<html lang=\"id\">\n<head>\n  <meta charset=\"UTF-8\" />\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />\n  <title>$folderName</title>\n  <script src=\"https://cdn.tailwindcss.com\"></script>\n</head>\n<body class=\"bg-zinc-950 text-zinc-100 min-h-screen flex items-center justify-center\">\n  <div class=\"p-6 rounded-xl bg-zinc-900 border border-zinc-800 text-center\">\n    <h1 class=\"text-2xl font-bold text-purple-400\">$folderName</h1>\n    <p class=\"mt-2 text-zinc-400\">Dibuat dengan Duyzz Manager v1.1.0</p>\n    <button id=\"btn\" class=\"mt-4 px-4 py-2 bg-purple-600 rounded-lg\">Klik Saya</button>\n  </div>\n  <script src=\"app.js\"></script>\n</body>\n</html>\n"
                        )
                        File(targetDir, "app.js").writeText(
                            "document.getElementById('btn').addEventListener('click', () => {\n  console.log('Tombol diklik!');\n  alert('Halo dari Duyzz Web App!');\n});\n"
                        )
                    }
                    ProjectTemplate.CONFIG_JS -> {
                        File(targetDir, "config.js").writeText(
                            "module.exports = {\n  appName: '$folderName',\n  prefix: '/',\n  debug: true,\n  owner: '@duyzz12'\n};\n"
                        )
                    }
                    ProjectTemplate.ROBLOX_LUAU -> {
                        File(targetDir, "main.luau").writeText(
                            "local Players = game:GetService(\"Players\")\nlocal RunService = game:GetService(\"RunService\")\nlocal LocalPlayer = Players.LocalPlayer\n\nlocal part = Instance.new(\"Part\")\npart.Anchored = true\npart.Parent = workspace\n\ntask.spawn(function()\n  while task.wait(1) do\n    print(\"Running on:\", LocalPlayer and LocalPlayer.Name or \"Server\")\n  end\nend)\n"
                        )
                    }
                }
                OperationResult.Success("Project '${template.title}' dibuat di ${targetDir.name}/")
            } catch (e: Exception) {
                OperationResult.Error("Gagal membuat project: ${e.localizedMessage}")
            }
        }
}
