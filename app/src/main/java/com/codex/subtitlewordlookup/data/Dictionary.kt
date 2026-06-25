package com.codex.subtitlewordlookup.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale

data class WordMeaning(
    val word: String,
    val phonetic: String = "",
    val meaning: String,
    val example: String = ""
)

class Dictionary(context: Context) {
    private val entries: Map<String, WordMeaning> by lazy {
        fallbackEntries + loadAssetEntries(context)
    }
    private val database: SQLiteDatabase? by lazy {
        openBundledDatabase(context)
    }

    fun close() {
        database?.close()
    }

    private fun loadAssetEntries(context: Context): Map<String, WordMeaning> {
        return runCatching {
            context.assets.open("dictionary.tsv").bufferedReader().useLines { lines ->
                lines
                    .map { it.trim() }
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .mapNotNull { line ->
                        val parts = line.split('\t')
                        val word = parts.getOrNull(0)?.trim()?.lowercase().orEmpty()
                        val meaning = parts.getOrNull(2)?.trim().orEmpty()
                        if (word.isBlank() || meaning.isBlank()) {
                            null
                        } else {
                            word to WordMeaning(
                                word = word,
                                phonetic = parts.getOrNull(1)?.trim().orEmpty(),
                                meaning = meaning,
                                example = parts.getOrNull(3)?.trim().orEmpty()
                            )
                        }
                    }
                    .toMap()
            }
        }.getOrDefault(emptyMap())
    }

    private fun openBundledDatabase(context: Context): SQLiteDatabase? {
        val dbName = "dictionary.db"
        val dbFile = File(context.filesDir, dbName)
        return runCatching {
            if (!dbFile.exists()) {
                context.assets.open(dbName).use { input ->
                    dbFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        }.getOrNull()
    }

    private val fallbackEntries = mapOf(
        "about" to WordMeaning("about", "əˈbaʊt", "关于；大约；到处"),
        "accept" to WordMeaning("accept", "əkˈsept", "接受；认可"),
        "actually" to WordMeaning("actually", "ˈæktʃuəli", "实际上；事实上"),
        "after" to WordMeaning("after", "ˈæftər", "在……之后"),
        "again" to WordMeaning("again", "əˈɡen", "再次；又一次"),
        "because" to WordMeaning("because", "bɪˈkɔːz", "因为"),
        "believe" to WordMeaning("believe", "bɪˈliːv", "相信；认为"),
        "account" to WordMeaning("account", "əˈkaʊnt", "账户；说明；认为"),
        "add" to WordMeaning("add", "æd", "添加；增加"),
        "agree" to WordMeaning("agree", "əˈɡriː", "同意；赞成"),
        "app" to WordMeaning("app", "æp", "应用程序"),
        "bookmark" to WordMeaning("bookmark", "ˈbʊkmɑːrk", "书签"),
        "change" to WordMeaning("change", "tʃeɪndʒ", "改变；变化；零钱"),
        "chrome" to WordMeaning("chrome", "kroʊm", "Chrome 浏览器；铬"),
        "continue" to WordMeaning("continue", "kənˈtɪnjuː", "继续"),
        "crash" to WordMeaning("crash", "kræʃ", "崩溃；撞击"),
        "data" to WordMeaning("data", "ˈdeɪtə", "数据"),
        "device" to WordMeaning("device", "dɪˈvaɪs", "设备"),
        "different" to WordMeaning("different", "ˈdɪfrənt", "不同的"),
        "example" to WordMeaning("example", "ɪɡˈzæmpəl", "例子；榜样"),
        "get" to WordMeaning("get", "ɡet", "获得；得到；变得"),
        "gmail" to WordMeaning("gmail", "ˈdʒiːmeɪl", "Gmail 邮箱服务"),
        "google" to WordMeaning("google", "ˈɡuːɡəl", "谷歌；用谷歌搜索"),
        "help" to WordMeaning("help", "help", "帮助"),
        "important" to WordMeaning("important", "ɪmˈpɔːrtnt", "重要的"),
        "improve" to WordMeaning("improve", "ɪmˈpruːv", "改进；提高"),
        "jun" to WordMeaning("jun", "dʒuːn", "六月 June 的缩写"),
        "language" to WordMeaning("language", "ˈlæŋɡwɪdʒ", "语言"),
        "make" to WordMeaning("make", "meɪk", "制作；使成为"),
        "manage" to WordMeaning("manage", "ˈmænɪdʒ", "管理；设法完成"),
        "maybe" to WordMeaning("maybe", "ˈmeɪbi", "也许；可能"),
        "meaning" to WordMeaning("meaning", "ˈmiːnɪŋ", "意思；含义"),
        "message" to WordMeaning("message", "ˈmesɪdʒ", "消息；信息"),
        "more" to WordMeaning("more", "mɔːr", "更多；更加"),
        "own" to WordMeaning("own", "oʊn", "自己的；拥有"),
        "password" to WordMeaning("password", "ˈpæswɜːrd", "密码"),
        "people" to WordMeaning("people", "ˈpiːpəl", "人们"),
        "phone" to WordMeaning("phone", "foʊn", "电话；手机"),
        "photo" to WordMeaning("photo", "ˈfoʊtoʊ", "照片"),
        "play" to WordMeaning("play", "pleɪ", "播放；玩；演奏"),
        "problem" to WordMeaning("problem", "ˈprɑːbləm", "问题；难题"),
        "really" to WordMeaning("really", "ˈriːəli", "真正地；很；确实"),
        "remember" to WordMeaning("remember", "rɪˈmembər", "记得；想起"),
        "send" to WordMeaning("send", "send", "发送；派遣"),
        "service" to WordMeaning("service", "ˈsɜːrvɪs", "服务"),
        "sign" to WordMeaning("sign", "saɪn", "登录；签名；标志"),
        "something" to WordMeaning("something", "ˈsʌmθɪŋ", "某事；某物"),
        "store" to WordMeaning("store", "stɔːr", "商店；存储"),
        "term" to WordMeaning("term", "tɜːrm", "条款；术语；期限"),
        "understand" to WordMeaning("understand", "ˌʌndərˈstænd", "理解；明白"),
        "usage" to WordMeaning("usage", "ˈjuːsɪdʒ", "使用；用法"),
        "video" to WordMeaning("video", "ˈvɪdioʊ", "视频；录像"),
        "watch" to WordMeaning("watch", "wɑːtʃ", "观看；手表"),
        "word" to WordMeaning("word", "wɜːrd", "单词；话语"),
        "would" to WordMeaning("would", "wʊd", "将会；愿意；常用于虚拟语气"),
        "youtube" to WordMeaning("youtube", "ˈjuːtuːb", "YouTube 视频平台")
    )

    fun lookup(rawWord: String): WordMeaning {
        val cleaned = cleanLookupTerm(rawWord)
        if (cleaned.contains(' ')) {
            return lookupPhrase(cleaned, rawWord)
        }
        lookupDatabase(cleaned)?.let { return it }
        val direct = entries[cleaned]
        if (direct != null) return direct

        val lemma = guessLemma(cleaned)
        lookupDatabase(lemma)?.let { base ->
            return if (lemma == cleaned) base else base.copy(word = cleaned, meaning = "${base.meaning}（原形：$lemma）")
        }
        val base = entries[lemma]
        if (base != null) {
            return base.copy(word = cleaned, meaning = "${base.meaning}（原形：$lemma）")
        }

        return WordMeaning(
            word = cleaned.ifBlank { rawWord },
            meaning = "本地小词库暂未收录。后续版本可接入完整离线词典或在线词典。"
        )
    }

    private fun lookupPhrase(cleaned: String, rawText: String): WordMeaning {
        PhraseLibrary.lookup(cleaned)?.let { phrase ->
            return WordMeaning(
                word = phrase.canonical,
                meaning = phrase.meaning,
                example = phrase.example
            )
        }
        lookupDatabase(cleaned)?.let { return it }
        entries[cleaned]?.let { return it }

        val wordHints = cleaned
            .split(' ')
            .mapNotNull { word ->
                lookupDatabase(word) ?: entries[word] ?: entries[guessLemma(word)]
            }
            .take(4)

        val hintText = if (wordHints.isEmpty()) {
            "No local phrase entry yet."
        } else {
            wordHints.joinToString("\n") { "${it.word}: ${it.meaning}" }
        }

        return WordMeaning(
            word = cleaned.ifBlank { rawText },
            meaning = "Phrase / subtitle segment\n$hintText"
        )
    }

    private fun lookupDatabase(word: String): WordMeaning? {
        if (word.isBlank()) return null
        val db = database ?: return null
        return db.rawQuery(
            "SELECT word, phonetic, translation, definition FROM entries WHERE word = ? LIMIT 1",
            arrayOf(word)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val translation = cursor.getString(2).orEmpty()
            val definition = cursor.getString(3).orEmpty()
            WordMeaning(
                word = cursor.getString(0).orEmpty(),
                phonetic = cursor.getString(1).orEmpty(),
                meaning = translation.ifBlank { definition.ifBlank { "词库中有该词，但暂无中文释义。" } },
                example = ""
            )
        }
    }

    private fun guessLemma(word: String): String {
        return when {
            word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
            word.endsWith("ing") && word.length > 5 -> word.dropLast(3)
            word.endsWith("ed") && word.length > 4 -> word.dropLast(2)
            word.endsWith("s") && word.length > 3 -> word.dropLast(1)
            else -> word
        }
    }

    private fun cleanLookupTerm(text: String): String {
        return text
            .lowercase(Locale.US)
            .replace(Regex("[\u2018\u2019\u201B\u2032]"), "'")
            .replace(Regex("[^a-z'\\-\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
