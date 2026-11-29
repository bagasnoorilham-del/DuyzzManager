package com.duyzz.manager.ui.editor

import android.os.Bundle
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionHelper
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleCompletionItem
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.util.MyCharacter
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import java.util.Locale

class DuyzzLanguage(
    extension: String,
    private val autoCompleteEnabled: Boolean = true
) : EmptyLanguage() {

    private val ext: String = extension.lowercase(Locale.ROOT)
    private val manager: DuyzzAnalyzeManager = DuyzzAnalyzeManager(ext)

    override fun getAnalyzeManager(): AnalyzeManager = manager

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) {
        if (!autoCompleteEnabled) return
        val prefix: String = CompletionHelper.computePrefix(content, position, MyCharacter::isJavaIdentifierPart)
        if (prefix.isEmpty()) return
        val suggestions: List<Pair<String, String>> = getSuggestionsForExtension(ext)
        for ((label, desc) in suggestions) {
            if (label.startsWith(prefix, ignoreCase = true) && label != prefix) {
                publisher.addItem(SimpleCompletionItem(label, desc, prefix.length, label))
            }
        }
    }

    private fun getSuggestionsForExtension(ext: String): List<Pair<String, String>> {
        return when (ext) {
            "js", "ts" -> listOf(
                "require('')" to "Node.js import",
                "async function " to "Async function",
                "await " to "Await Promise",
                "console.log()" to "Log output",
                "module.exports = " to "CommonJS export",
                "const { Telegraf } = require('telegraf');" to "Telegraf Bot",
                "const { default: makeWASocket } = require('@whiskeysockets/baileys');" to "Baileys WA Bot",
                "process.env." to "Environment var",
                "JSON.stringify()" to "Serialize JSON",
                "JSON.parse()" to "Parse JSON",
                "setTimeout(() => {}, 1000);" to "Timer",
                "fetch('')" to "HTTP Fetch",
                "return " to "Keyword",
                "function " to "Keyword",
                "const " to "Keyword"
            )
            "lua", "luau" -> listOf<Pair<String, String>>(
                Pair("""game:GetService("Players")""", "Roblox Service"),
                Pair("""game:GetService("RunService")""", "Roblox Service"),
                Pair("""game:GetService("ReplicatedStorage")""", "Roblox Service"),
                Pair("""Instance.new("Part")""", "Create Instance"),
                Pair("task.wait(1)", "Luau Wait"),
                Pair("task.spawn(function() end)", "Luau Thread"),
                Pair("LocalPlayer", "Players.LocalPlayer"),
                Pair("workspace", "Roblox Workspace"),
                Pair("Vector3.new(0, 0, 0)", "Vector3"),
                Pair("CFrame.new(0, 0, 0)", "CFrame"),
                Pair("local ", "Keyword"),
                Pair("function ", "Keyword"),
                Pair("return ", "Keyword"),
                Pair("elseif ", "Keyword")
            )
            "py" -> listOf<Pair<String, String>>(
                Pair("def main():", "Function"),
                Pair("async def ", "Async Function"),
                Pair("import ", "Import module"),
                Pair("from ", "From import"),
                Pair("print()", "Print stdout"),
                Pair("""if __name__ == "__main__":""", "Entrypoint"),
                Pair("with open('', 'r') as f:", "File IO"),
                Pair("return ", "Keyword"),
                Pair("class ", "Keyword")
            )
            "html", "htm" -> listOf<Pair<String, String>>(
                Pair("<!DOCTYPE html>", "HTML5 Doctype"),
                Pair("""<div class=""></div>""", "Container div"),
                Pair("""<script src=""></script>""", "Script tag"),
                Pair("""<link rel="stylesheet" href="" />""", "CSS link"),
                Pair("<button></button>", "Button"),
                Pair("""<input type="text" />""", "Input"),
                Pair("<style></style>", "Inline CSS")
            )
            "css" -> listOf(
                "display: flex;" to "Flexbox",
                "justify-content: center;" to "Flex align",
                "align-items: center;" to "Flex vertical",
                "background-color: #121212;" to "Background",
                "border-radius: 8px;" to "Radius",
                "padding: 12px;" to "Padding",
                "margin: 0;" to "Margin"
            )
            else -> listOf(
                "fun " to "Kotlin function",
                "val " to "Immutable",
                "var " to "Mutable",
                "class " to "Class",
                "return " to "Return"
            )
        }
    }

    private class DuyzzAnalyzeManager(private val ext: String) : SimpleAnalyzeManager<Unit>() {

        private val keywords: Set<String> = when (ext) {
            "kt", "kts" -> setOf(
                "package", "import", "class", "interface", "object", "fun", "val", "var",
                "if", "else", "when", "for", "while", "do", "return", "break", "continue",
                "try", "catch", "finally", "throw", "private", "public", "protected", "internal",
                "override", "open", "abstract", "sealed", "data", "enum", "companion", "suspend",
                "true", "false", "null", "this", "super", "in", "is", "as", "by", "init"
            )
            "java" -> setOf(
                "package", "import", "class", "interface", "enum", "extends", "implements",
                "public", "private", "protected", "static", "final", "abstract", "void", "return",
                "if", "else", "switch", "case", "default", "for", "while", "do", "break", "continue",
                "try", "catch", "finally", "throw", "throws", "new", "true", "false", "null", "this", "super"
            )
            "js", "ts" -> setOf(
                "function", "const", "let", "var", "if", "else", "for", "while", "do", "switch",
                "case", "default", "return", "break", "continue", "try", "catch", "finally", "throw",
                "class", "extends", "import", "export", "from", "async", "await", "new", "this",
                "typeof", "instanceof", "true", "false", "null", "undefined", "interface", "type", "require"
            )
            "lua", "luau" -> setOf(
                "local", "function", "end", "if", "then", "else", "elseif", "for", "in", "do",
                "while", "repeat", "until", "return", "break", "and", "or", "not", "true", "false", "nil", "continue"
            )
            "py" -> setOf(
                "def", "class", "import", "from", "as", "if", "elif", "else", "for", "while",
                "in", "return", "yield", "break", "continue", "pass", "try", "except", "finally",
                "raise", "with", "lambda", "and", "or", "not", "is", "True", "False", "None", "async", "await"
            )
            "c", "cpp", "h", "hpp" -> setOf(
                "include", "define", "if", "else", "for", "while", "do", "switch", "case", "default",
                "return", "break", "continue", "struct", "class", "public", "private", "protected",
                "void", "int", "long", "float", "double", "char", "bool", "const", "static", "auto",
                "namespace", "using", "template", "typename", "true", "false", "nullptr"
            )
            "sh" -> setOf(
                "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case",
                "esac", "function", "local", "export", "return", "exit", "echo", "set"
            )
            "json" -> setOf("true", "false", "null")
            "yaml", "yml", "toml" -> setOf("true", "false", "null", "yes", "no")
            else -> emptySet()
        }

        private val lineCommentPrefix: String? = when (ext) {
            "kt", "kts", "java", "js", "ts", "c", "cpp", "h", "hpp", "css" -> "//"
            "lua", "luau" -> "--"
            "py", "sh", "yaml", "yml", "toml", "env", "ini", "conf" -> "#"
            else -> null
        }

        override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
            val content: String = text.toString()
            val lines: List<String> = content.split('\n')
            val spansBuilder = MappedSpans.Builder(lines.size)

            val normalStyle: Long = TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
            val keywordStyle: Long = TextStyle.makeStyle(EditorColorScheme.KEYWORD)
            val stringStyle: Long = TextStyle.makeStyle(EditorColorScheme.LITERAL)
            val commentStyle: Long = TextStyle.makeStyle(EditorColorScheme.COMMENT)
            val numberStyle: Long = TextStyle.makeStyle(EditorColorScheme.ANNOTATION)
            val tagStyle: Long = TextStyle.makeStyle(EditorColorScheme.HTML_TAG)

            var inBlockComment = false

            for (lineIndex in lines.indices) {
                if (delegate.isCancelled) break
                val line: String = lines[lineIndex]
                val len: Int = line.length
                var i = 0

                if (len == 0) {
                    spansBuilder.addIfNeeded(lineIndex, 0, normalStyle)
                    continue
                }

                while (i < len) {
                    if (inBlockComment) {
                        val endIdx = line.indexOf("*/", i)
                        spansBuilder.addIfNeeded(lineIndex, i, commentStyle)
                        if (endIdx != -1) {
                            i = endIdx + 2
                            inBlockComment = false
                        } else {
                            i = len
                        }
                        continue
                    }

                    val c: Char = line[i]

                    if ((ext in setOf("kt", "kts", "java", "js", "ts", "c", "cpp", "css")) &&
                        c == '/' && i + 1 < len && line[i + 1] == '*'
                    ) {
                        spansBuilder.addIfNeeded(lineIndex, i, commentStyle)
                        val endIdx = line.indexOf("*/", i + 2)
                        if (endIdx != -1) {
                            i = endIdx + 2
                        } else {
                            inBlockComment = true
                            i = len
                        }
                        continue
                    }

                    if (lineCommentPrefix != null && line.startsWith(lineCommentPrefix, i)) {
                        spansBuilder.addIfNeeded(lineIndex, i, commentStyle)
                        i = len
                        continue
                    }

                    if ((ext == "html" || ext == "htm" || ext == "xml") && c == '<') {
                        spansBuilder.addIfNeeded(lineIndex, i, tagStyle)
                        val closeIdx = line.indexOf('>', i + 1)
                        i = if (closeIdx != -1) closeIdx + 1 else len
                        continue
                    }

                    if (c == 34.toChar() || c == 39.toChar()) {
                        val quote: Char = c
                        spansBuilder.addIfNeeded(lineIndex, i, stringStyle)
                        i++
                        while (i < len) {
                            if (line[i] == 92.toChar() && i + 1 < len) {
                                i += 2
                            } else if (line[i] == quote) {
                                i++
                                break
                            } else {
                                i++
                            }
                        }
                        continue
                    }

                    if (c.isDigit()) {
                        spansBuilder.addIfNeeded(lineIndex, i, numberStyle)
                        while (i < len && (line[i].isLetterOrDigit() || line[i] == '.')) {
                            i++
                        }
                        continue
                    }

                    if (c.isLetter() || c == '_') {
                        val start = i
                        while (i < len && (line[i].isLetterOrDigit() || line[i] == '_')) {
                            i++
                        }
                        val word: String = line.substring(start, i)
                        if (word in keywords) {
                            spansBuilder.addIfNeeded(lineIndex, start, keywordStyle)
                        } else {
                            spansBuilder.addIfNeeded(lineIndex, start, normalStyle)
                        }
                        continue
                    }

                    spansBuilder.addIfNeeded(lineIndex, i, normalStyle)
                    i++
                }
            }

            spansBuilder.determine(lines.size - 1)
            return Styles(spansBuilder.build())
        }
    }
}
