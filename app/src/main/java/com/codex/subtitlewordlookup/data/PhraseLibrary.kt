package com.codex.subtitlewordlookup.data

import java.util.Locale

data class PhraseDefinition(
    val canonical: String,
    val meaning: String,
    val example: String = "",
    val type: String = "phrase"
)

data class PhraseMatch(
    val startIndex: Int,
    val endIndex: Int,
    val text: String,
    val definition: PhraseDefinition,
    val priority: Int = 100
)

object PhraseLibrary {
    private val separableCanonicals = setOf(
        "back up", "bring back", "call back", "calm down", "check out", "figure out",
        "fill in", "fill out", "find out", "give away", "give back", "let down", "pick up",
        "point out", "pull out", "put away", "put down", "put on", "put out", "put up",
        "read out", "set up", "show around", "slow down", "speed up", "take away", "take off",
        "take out", "throw away", "throw out", "turn down", "turn off", "turn on", "turn up",
        "wake up", "warm up", "write down"
    )

    private val entries = listOf(
        entry("such as", "例如；诸如", exact("such"), exact("as")),
        entry("because of", "因为；由于", exact("because"), exact("of")),
        entry("ask for", "请求；要求", forms("ask"), exact("for")),
        entry("look for", "寻找", forms("look"), exact("for")),
        entry("look at", "看；注视", forms("look"), exact("at")),
        entry("look like", "看起来像", forms("look"), exact("like")),
        entry("look up", "查找；抬头看", forms("look"), exact("up")),
        entry("look out", "小心；当心", forms("look"), exact("out")),
        entry("look after", "照顾；照看", forms("look"), exact("after")),
        entry("look around", "四处看看", forms("look"), exact("around")),
        entry("look back", "回头看；回顾", forms("look"), exact("back")),
        entry("look into", "调查；研究", forms("look"), exact("into")),
        entry("look forward to", "期待；盼望", forms("look"), exact("forward"), exact("to")),
        entry("be able to", "能够；有能力", forms("be"), exact("able"), exact("to")),
        entry("be going to", "将要；打算", forms("be"), forms("go"), exact("to")),
        entry("be supposed to", "应该；理应", forms("be"), exact("supposed"), exact("to")),
        entry("be about to", "即将；正要", forms("be"), exact("about"), exact("to")),
        entry("be used to", "习惯于", forms("be"), exact("used"), exact("to")),
        entry("have to", "不得不；必须", forms("have"), exact("to")),
        entry("have got to", "必须；不得不", forms("have"), exact("got"), exact("to")),
        entry("used to", "过去常常", exact("used"), exact("to")),
        entry("according to", "根据；按照", exact("according"), exact("to")),
        entry("a lot of", "许多；大量", exact("a"), exact("lot"), exact("of")),
        entry("lots of", "许多；大量", exact("lots"), exact("of")),
        entry("plenty of", "大量；充足", exact("plenty"), exact("of")),
        entry("a couple of", "几个；一对", exact("a"), exact("couple"), exact("of")),
        entry("kind of", "有点；某种", exact("kind"), exact("of")),
        entry("sort of", "有点；可以说是", exact("sort"), exact("of")),
        entry("out of", "从……里面出来；由于；缺少", exact("out"), exact("of")),
        entry("in front of", "在……前面", exact("in"), exact("front"), exact("of")),
        entry("next to", "紧挨着；在……旁边", exact("next"), exact("to")),
        entry("close to", "接近；靠近", exact("close"), exact("to")),
        entry("far from", "远离；远非", exact("far"), exact("from")),
        entry("away from", "远离", exact("away"), exact("from")),
        entry("up to", "多达；取决于；由……决定", exact("up"), exact("to")),
        entry("due to", "由于；因为", exact("due"), exact("to")),
        entry("thanks to", "多亏；由于", exact("thanks"), exact("to")),
        entry("at least", "至少", exact("at"), exact("least")),
        entry("at first", "起初", exact("at"), exact("first")),
        entry("at once", "立刻；马上", exact("at"), exact("once")),
        entry("at all", "根本；究竟", exact("at"), exact("all")),
        entry("at the same time", "同时", exact("at"), exact("the"), exact("same"), exact("time")),
        entry("for example", "例如", exact("for"), exact("example")),
        entry("for sure", "肯定；当然", exact("for"), exact("sure")),
        entry("on purpose", "故意地", exact("on"), exact("purpose")),
        entry("on time", "准时", exact("on"), exact("time")),
        entry("in time", "及时", exact("in"), exact("time")),
        entry("in fact", "事实上", exact("in"), exact("fact")),
        entry("in case", "以防；万一", exact("in"), exact("case")),
        entry("in common", "共同；共有", exact("in"), exact("common")),
        entry("in the middle of", "在……中间；正处于", exact("in"), exact("the"), exact("middle"), exact("of")),
        entry("instead of", "代替；而不是", exact("instead"), exact("of")),
        entry("take care of", "照顾；处理", forms("take"), exact("care"), exact("of")),
        entry("take a look", "看一看", forms("take"), exact("a"), exact("look")),
        entry("take a look at", "看一看；瞧一瞧", forms("take"), exact("a"), exact("look"), exact("at")),
        entry("take place", "发生；举行", forms("take"), exact("place")),
        entry("take over", "接管；接手", forms("take"), exact("over")),
        entry("take out", "取出；带出去", forms("take"), exact("out")),
        entry("take away", "拿走；带走", forms("take"), exact("away")),
        entry("take it easy", "别紧张；放轻松", forms("take"), exact("it"), exact("easy")),
        entry("come from", "来自", forms("come"), exact("from")),
        entry("come on", "快点；加油；得了吧；拜托", forms("come"), exact("on")),
        entry("come in", "进来", forms("come"), exact("in")),
        entry("come out", "出来；出版；显现", forms("come"), exact("out")),
        entry("come up", "出现；被提到；走近", forms("come"), exact("up")),
        entry("come up with", "想出；提出", forms("come"), exact("up"), exact("with")),
        entry("come back", "回来", forms("come"), exact("back")),
        entry("come across", "偶然遇见；被理解", forms("come"), exact("across")),
        entry("go through", "经历；穿过；仔细检查", forms("go"), exact("through")),
        entry("go on", "继续；发生", forms("go"), exact("on")),
        entry("go in", "进去", forms("go"), exact("in")),
        entry("go out", "出去；熄灭；约会", forms("go"), exact("out")),
        entry("go back", "回去；追溯", forms("go"), exact("back")),
        entry("go away", "离开；消失", forms("go"), exact("away")),
        entry("go ahead", "继续；先请", forms("go"), exact("ahead")),
        entry("go over", "复习；检查", forms("go"), exact("over")),
        entry("get rid of", "摆脱；除掉", forms("get"), exact("rid"), exact("of")),
        entry("get up", "起床；站起来", forms("get"), exact("up")),
        entry("get out", "出去；离开", forms("get"), exact("out")),
        entry("get in", "进入；到达", forms("get"), exact("in")),
        entry("get into", "进入；陷入；开始喜欢", forms("get"), exact("into")),
        entry("get on", "上车；进展", forms("get"), exact("on")),
        entry("get off", "下车；离开", forms("get"), exact("off")),
        entry("get over", "克服；恢复过来", forms("get"), exact("over")),
        entry("get back", "回来；取回", forms("get"), exact("back")),
        entry("get along with", "与……相处", forms("get"), exact("along"), exact("with")),
        entry("get used to", "习惯于", forms("get"), exact("used"), exact("to")),
        entry("as soon as", "一……就……", exact("as"), exact("soon"), exact("as")),
        entry("as long as", "只要；和……一样长", exact("as"), exact("long"), exact("as")),
        entry("as well as", "也；和……一样好", exact("as"), exact("well"), exact("as")),
        entry("even if", "即使", exact("even"), exact("if")),
        entry("even though", "尽管；虽然", exact("even"), exact("though")),
        entry("all the time", "一直；总是", exact("all"), exact("the"), exact("time")),
        entry("right now", "现在；马上", exact("right"), exact("now")),
        entry("right away", "马上；立刻", exact("right"), exact("away")),
        entry("no longer", "不再", exact("no"), exact("longer")),
        entry("no matter", "无论；不管", exact("no"), exact("matter")),
        entry("of course", "当然", exact("of"), exact("course")),
        entry("by the way", "顺便说一下", exact("by"), exact("the"), exact("way")),
        entry("in order to", "为了", exact("in"), exact("order"), exact("to")),
        entry("so that", "以便；所以", exact("so"), exact("that")),
        entry("rather than", "而不是", exact("rather"), exact("than")),
        entry("deal with", "处理；应对", forms("deal"), exact("with")),
        entry("depend on", "依靠；取决于", forms("depend"), exact("on")),
        entry("check it out", "看一下；瞧瞧；了解一下", forms("check"), exact("it"), exact("out")),
        entry("check out", "查看；结账离开；很酷", forms("check"), exact("out")),
        entry("check in", "登记入住；报到", forms("check"), exact("in")),
        entry("check on", "检查；确认……情况", forms("check"), exact("on")),
        entry("check for", "检查是否有；寻找", forms("check"), exact("for")),
        entry("check over", "仔细检查", forms("check"), exact("over")),
        entry("turn on", "打开", forms("turn"), exact("on")),
        entry("turn off", "关闭", forms("turn"), exact("off")),
        entry("turn around", "转身；好转", forms("turn"), exact("around")),
        entry("turn into", "变成", forms("turn"), exact("into")),
        entry("turn out", "结果是；证明是", forms("turn"), exact("out")),
        entry("turn up", "出现；调高", forms("turn"), exact("up")),
        entry("turn down", "拒绝；调低", forms("turn"), exact("down")),
        entry("pick up", "捡起；接人；学会", forms("pick"), exact("up")),
        entry("give up", "放弃", forms("give"), exact("up")),
        entry("give away", "赠送；泄露", forms("give"), exact("away")),
        entry("give back", "归还", forms("give"), exact("back")),
        entry("give in", "屈服；让步", forms("give"), exact("in")),
        entry("figure out", "弄明白；解决", forms("figure"), exact("out")),
        entry("find out", "查明；发现", forms("find"), exact("out")),
        entry("hang out", "闲逛；出去玩", forms("hang"), exact("out")),
        entry("put on", "穿上；上演", forms("put"), exact("on")),
        entry("put out", "扑灭；伸出；发布", forms("put"), exact("out")),
        entry("put up", "举起；张贴；提供住宿", forms("put"), exact("up")),
        entry("put down", "放下；写下；贬低", forms("put"), exact("down")),
        entry("put away", "收起来；放好", forms("put"), exact("away")),
        entry("take off", "脱下；起飞", forms("take"), exact("off")),
        entry("run into", "偶遇；撞上；遇到困难", forms("run"), exact("into")),
        entry("run away", "逃跑；离开", forms("run"), exact("away")),
        entry("run out of", "用完；耗尽", forms("run"), exact("out"), exact("of")),
        entry("make sure", "确保；确认", forms("make"), exact("sure")),
        entry("make up", "编造；化妆；组成；和好", forms("make"), exact("up")),
        entry("make sense", "有道理；讲得通", forms("make"), exact("sense")),
        entry("make it", "成功；赶上；做到", forms("make"), exact("it")),
        entry("keep going", "继续前进；坚持下去", forms("keep"), exact("going")),
        entry("keep up", "跟上；保持", forms("keep"), exact("up")),
        entry("keep on", "继续", forms("keep"), exact("on")),
        entry("keep away from", "远离", forms("keep"), exact("away"), exact("from")),
        entry("bring up", "提出；养育", forms("bring"), exact("up")),
        entry("bring back", "带回；使想起", forms("bring"), exact("back")),
        entry("call back", "回电话；叫回来", forms("call"), exact("back")),
        entry("call off", "取消", forms("call"), exact("off")),
        entry("call on", "拜访；号召", forms("call"), exact("on")),
        entry("move on", "继续前进；翻篇", forms("move"), exact("on")),
        entry("end up", "最终；结果是", forms("end"), exact("up")),
        entry("show up", "出现；露面", forms("show"), exact("up")),
        entry("set up", "建立；安排", forms("set"), exact("up")),
        entry("work out", "锻炼；解决；进展顺利", forms("work"), exact("out")),
        entry("hold on", "等一下；坚持", forms("hold"), exact("on")),
        entry("break down", "出故障；崩溃；分解", forms("break"), exact("down")),
        entry("break up", "分手；打碎；解散", forms("break"), exact("up")),
        entry("let go", "放手；松开", forms("let"), exact("go")),
        entry("let down", "使失望", forms("let"), exact("down")),
        entry("wait for", "等待", forms("wait"), exact("for")),
        entry("listen to", "听；听从", forms("listen"), exact("to")),
        entry("talk about", "谈论", forms("talk"), exact("about")),
        entry("talk to", "和……说话", forms("talk"), exact("to")),
        entry("think about", "考虑；想起", forms("think"), exact("about")),
        entry("think of", "想到；认为", forms("think"), exact("of")),
        entry("try on", "试穿", forms("try"), exact("on")),
        entry("try out", "试用；试验", forms("try"), exact("out")),
        entry("try to", "试图；努力做", forms("try"), exact("to")),
        entry("pay attention to", "注意；留意", forms("pay"), exact("attention"), exact("to")),
        entry("pay for", "支付；为……付出代价", forms("pay"), exact("for")),
        entry("care about", "关心；在乎", forms("care"), exact("about")),
        entry("care for", "照顾；喜欢", forms("care"), exact("for")),
        entry("point out", "指出", forms("point"), exact("out")),
        entry("point to", "指向；表明", forms("point"), exact("to")),
        entry("fill in", "填写；临时代替", forms("fill"), exact("in")),
        entry("fill out", "填写；填好", forms("fill"), exact("out")),
        entry("fill up", "装满；填满", forms("fill"), exact("up")),
        entry("write down", "写下；记下", forms("write"), exact("down")),
        entry("write about", "写关于……", forms("write"), exact("about")),
        entry("read through", "通读；从头读到尾", forms("read"), exact("through")),
        entry("read out", "朗读；读出", forms("read"), exact("out")),
        entry("sit down", "坐下", forms("sit"), exact("down")),
        entry("stand up", "站起来", forms("stand"), exact("up")),
        entry("walk away", "走开；离开", forms("walk"), exact("away")),
        entry("walk around", "四处走走", forms("walk"), exact("around")),
        entry("drive through", "开车穿过；快速处理", forms("drive"), exact("through")),
        entry("pull over", "靠边停车", forms("pull"), exact("over")),
        entry("pull out", "拔出；驶出；退出", forms("pull"), exact("out")),
        entry("push through", "坚持完成；挤过去", forms("push"), exact("through")),
        entry("show off", "炫耀；卖弄", forms("show"), exact("off")),
        entry("show around", "带……参观", forms("show"), exact("around")),
        entry("wake up", "醒来；叫醒", forms("wake"), exact("up")),
        entry("warm up", "热身；变暖", forms("warm"), exact("up")),
        entry("calm down", "冷静下来", forms("calm"), exact("down")),
        entry("slow down", "慢下来；减速", forms("slow"), exact("down")),
        entry("speed up", "加速", forms("speed"), exact("up")),
        entry("back up", "支持；倒车；备份", forms("back"), exact("up")),
        entry("head down to", "前往；朝……方向去", forms("head"), exact("down"), exact("to"), type = "learning_chunk", priority = 96),
        entry("head down", "前往；往下走；朝……方向去", forms("head"), exact("down"), type = "learning_chunk", priority = 92),
        entry("head up to", "前往；朝……方向去", forms("head"), exact("up"), exact("to"), type = "learning_chunk", priority = 94),
        entry("head over to", "前往；到……去", forms("head"), exact("over"), exact("to"), type = "learning_chunk", priority = 94),
        entry("head back", "返回", forms("head"), exact("back")),
        entry("head out", "出发；离开", forms("head"), exact("out")),
        entry("sign up", "报名；注册", forms("sign"), exact("up")),
        entry("log in", "登录", forms("log"), exact("in")),
        entry("log out", "退出登录", forms("log"), exact("out")),
        entry("hang on", "等一下；坚持", forms("hang"), exact("on")),
        entry("carry on", "继续", forms("carry"), exact("on")),
        entry("carry out", "执行；完成", forms("carry"), exact("out")),
        entry("throw away", "扔掉", forms("throw"), exact("away")),
        entry("throw out", "扔出；丢弃", forms("throw"), exact("out"))
    ).sortedByDescending { it.patterns.size }

    fun lookup(rawText: String): PhraseDefinition? {
        val tokens = tokenize(rawText)
        return findMatches(tokens).firstOrNull { it.startIndex == 0 && it.endIndex == tokens.size }?.definition
    }

    fun findMatches(rawTokens: List<String>): List<PhraseMatch> {
        val tokens = rawTokens.map(::normalizeToken)
        val used = BooleanArray(tokens.size)
        val matches = mutableListOf<PhraseMatch>()
        for (index in tokens.indices) {
            if (used[index] || tokens[index].isBlank()) continue
            val candidates = mutableListOf<PhraseMatch>()
            entries.filter { phrase ->
                index + phrase.patterns.size <= tokens.size &&
                    phrase.patterns.indices.all { offset ->
                        phrase.patterns[offset].matches(tokens[index + offset])
                    }
            }.forEach { entry ->
                candidates += createMatch(rawTokens, index, index + entry.patterns.size, entry)
            }
            entries.asSequence()
                .filter { it.separable && it.patterns.size == 2 && it.patterns[0].matches(tokens[index]) }
                .forEach { entry ->
                    val lastParticleIndex = minOf(index + entry.maxGap + 1, tokens.lastIndex)
                    for (particleIndex in index + 2..lastParticleIndex) {
                        if (entry.patterns[1].matches(tokens[particleIndex])) {
                            candidates += createMatch(rawTokens, index, particleIndex + 1, entry, 4)
                            break
                        }
                    }
                }
            val candidate = candidates
                .filter { match -> (match.startIndex until match.endIndex).none { used[it] } }
                .maxWithOrNull(compareBy<PhraseMatch> { it.priority }
                    .thenBy { it.endIndex - it.startIndex }
                    .thenBy { it.definition.canonical.length }) ?: continue
            for (i in candidate.startIndex until candidate.endIndex) used[i] = true
            matches += candidate
        }
        return matches.sortedBy { it.startIndex }
    }

    private fun createMatch(
        rawTokens: List<String>,
        start: Int,
        end: Int,
        entry: PhrasePattern,
        priorityPenalty: Int = 0
    ) = PhraseMatch(
        startIndex = start,
        endIndex = end,
        text = rawTokens.subList(start, end).joinToString(" ") { it.trim() },
        definition = entry.definition,
        priority = entry.priority - priorityPenalty
    )

    private fun tokenize(text: String): List<String> {
        return text.split(Regex("\\s+")).filter { it.isNotBlank() }
    }

    private fun normalizeToken(text: String): String {
        return text
            .lowercase(Locale.US)
            .replace(Regex("[\\u2018\\u2019\\u201B\\u2032]"), "'")
            .replace(Regex("[^a-z'\\-]"), "")
            .trim()
    }

    private data class PhrasePattern(
        val definition: PhraseDefinition,
        val patterns: List<Regex>,
        val separable: Boolean,
        val maxGap: Int,
        val priority: Int
    )

    private fun entry(
        canonical: String,
        meaning: String,
        vararg tokenPatterns: Regex,
        example: String = "",
        type: String = "phrase",
        priority: Int = 100
    ): PhrasePattern {
        return PhrasePattern(
            definition = PhraseDefinition(canonical = canonical, meaning = meaning, example = example, type = type),
            patterns = tokenPatterns.toList(),
            separable = canonical in separableCanonicals,
            maxGap = if (canonical in separableCanonicals) 4 else 0,
            priority = priority
        )
    }

    private fun exact(token: String): Regex = Regex(Regex.escape(token))

    private fun forms(base: String): Regex {
        val variants = when (base) {
            "ask" -> listOf("ask", "asks", "asked", "asking")
            "look" -> listOf("look", "looks", "looked", "looking")
            "be" -> listOf("be", "am", "is", "are", "was", "were", "been", "being")
            "go" -> listOf("go", "goes", "went", "gone", "going")
            "have" -> listOf("have", "has", "had", "having")
            "take" -> listOf("take", "takes", "took", "taken", "taking")
            "come" -> listOf("come", "comes", "came", "coming")
            "get" -> listOf("get", "gets", "got", "gotten", "getting")
            "make" -> listOf("make", "makes", "made", "making")
            "keep" -> listOf("keep", "keeps", "kept", "keeping")
            "bring" -> listOf("bring", "brings", "brought", "bringing")
            "call" -> listOf("call", "calls", "called", "calling")
            "move" -> listOf("move", "moves", "moved", "moving")
            "end" -> listOf("end", "ends", "ended", "ending")
            "show" -> listOf("show", "shows", "showed", "shown", "showing")
            "set" -> listOf("set", "sets", "setting")
            "work" -> listOf("work", "works", "worked", "working")
            "hold" -> listOf("hold", "holds", "held", "holding")
            "break" -> listOf("break", "breaks", "broke", "broken", "breaking")
            "let" -> listOf("let", "lets", "letting")
            "wait" -> listOf("wait", "waits", "waited", "waiting")
            "listen" -> listOf("listen", "listens", "listened", "listening")
            "talk" -> listOf("talk", "talks", "talked", "talking")
            "think" -> listOf("think", "thinks", "thought", "thinking")
            "check" -> listOf("check", "checks", "checked", "checking")
            "try" -> listOf("try", "tries", "tried", "trying")
            "pay" -> listOf("pay", "pays", "paid", "paying")
            "care" -> listOf("care", "cares", "cared", "caring")
            "point" -> listOf("point", "points", "pointed", "pointing")
            "fill" -> listOf("fill", "fills", "filled", "filling")
            "write" -> listOf("write", "writes", "wrote", "written", "writing")
            "read" -> listOf("read", "reads", "reading")
            "sit" -> listOf("sit", "sits", "sat", "sitting")
            "stand" -> listOf("stand", "stands", "stood", "standing")
            "walk" -> listOf("walk", "walks", "walked", "walking")
            "drive" -> listOf("drive", "drives", "drove", "driven", "driving")
            "pull" -> listOf("pull", "pulls", "pulled", "pulling")
            "push" -> listOf("push", "pushes", "pushed", "pushing")
            "wake" -> listOf("wake", "wakes", "woke", "woken", "waking")
            "warm" -> listOf("warm", "warms", "warmed", "warming")
            "calm" -> listOf("calm", "calms", "calmed", "calming")
            "slow" -> listOf("slow", "slows", "slowed", "slowing")
            "speed" -> listOf("speed", "speeds", "sped", "speeded", "speeding")
            "back" -> listOf("back", "backs", "backed", "backing")
            "head" -> listOf("head", "heads", "headed", "heading")
            "sign" -> listOf("sign", "signs", "signed", "signing")
            "log" -> listOf("log", "logs", "logged", "logging")
            "carry" -> listOf("carry", "carries", "carried", "carrying")
            "throw" -> listOf("throw", "throws", "threw", "thrown", "throwing")
            "deal" -> listOf("deal", "deals", "dealt", "dealing")
            "depend" -> listOf("depend", "depends", "depended", "depending")
            "turn" -> listOf("turn", "turns", "turned", "turning")
            "pick" -> listOf("pick", "picks", "picked", "picking")
            "give" -> listOf("give", "gives", "gave", "given", "giving")
            "figure" -> listOf("figure", "figures", "figured", "figuring")
            "find" -> listOf("find", "finds", "found", "finding")
            "hang" -> listOf("hang", "hangs", "hung", "hanging")
            "put" -> listOf("put", "puts", "putting")
            "run" -> listOf("run", "runs", "ran", "running")
            else -> listOf(base, "${base}s", "${base}ed", "${base}ing")
        }
        return Regex(variants.joinToString("|") { Regex.escape(it) })
    }
}
