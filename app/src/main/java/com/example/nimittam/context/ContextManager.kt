package com.example.nimittam.context

import com.example.nimittam.model.ChatMessage

object ContextManager {

    private const val CHARS_PER_TOKEN = 3.5
    const val MAX_PREFILL_TOKENS = 7000
    private const val TRIGGER_RATIO = 0.80f
    private const val SAFE_RATIO = 0.40f
    private val GREETINGS = setOf(
        "hi", "hello", "hey", "hii", "heyy", "heyo",
        "good morning", "good evening", "good afternoon",
        "thanks", "thank you", "ok", "okay", "okayy",
        "sup", "yo", "howdy", "what's up", "wassup"
    )

    private val FACT_PATTERNS = listOf(
        Regex("""[Mm]y name is [A-Z][a-z]+(?:\s[A-Z][a-z]+)*"""),
        Regex("""[Ii](?:'?)m (?:a |an |the )?[A-Z][a-z]+(?:\s[A-Z][a-z]+)*"""),
        Regex("""[Ii] (?:like|love|enjoy|prefer|hate|dislike|want|need|have|use|work|live|study|play|read|watch) [^.!?\n]{8,80}"""),
        Regex("""[Ii] (?:am|was) (?:born|raised|from|in|at|located) [^.!?\n]{8,80}"""),
        Regex("""[Mm]y (?:favorite|best|worst|first|last|current|new|old) [^.!?\n]{8,80}"""),
        Regex("""[Ii]'?ve (?:been|had|done|seen|read|watched|visited|tried|used|created|built|made) [^.!?\n]{8,80}"""),
    )

    fun estimateTokens(text: String): Int =
        (text.length / CHARS_PER_TOKEN).toInt().coerceAtLeast(1)

    fun estimateConversationTokens(messages: List<ChatMessage>): Int =
        messages.sumOf { estimateTokens(it.displayText()) }

    fun getContextUsagePercent(messages: List<ChatMessage>): Int {
        if (messages.size < 2) return 0
        val used = estimateConversationTokens(messages)
        return ((used.toFloat() / MAX_PREFILL_TOKENS) * 100).toInt().coerceIn(0, 100)
    }

    fun isApproachingLimit(messages: List<ChatMessage>): Boolean {
        if (messages.size < 4) return false
        val used = estimateConversationTokens(messages)
        return used > (MAX_PREFILL_TOKENS * TRIGGER_RATIO).toInt()
    }

    data class PruneDecision(
        val shouldPrune: Boolean,
        val messagesToKeep: List<ChatMessage>? = null,
        val droppedMessages: List<ChatMessage>? = null,
        val droppedCount: Int = 0
    )

    fun extractMemories(messages: List<ChatMessage>, existingMemories: List<String>): List<String> {
        val memories = existingMemories.toMutableList()
        val existingSet = existingMemories.toHashSet()

        for (msg in messages) {
            val text = msg.displayText()
            for (pattern in FACT_PATTERNS) {
                for (match in pattern.findAll(text)) {
                    val fact = match.value.trim()
                    if (fact.length in 10..150 && fact !in existingSet) {
                        memories.add(fact)
                        existingSet.add(fact)
                    }
                }
            }
        }
        return memories
    }

    fun buildMemoryPrompt(memories: List<String>): String {
        if (memories.isEmpty()) return ""
        val included = mutableListOf<String>()
        var tokenBudget = 300
        for (memory in memories) {
            val memTokens = estimateTokens(memory)
            if (memTokens > tokenBudget) break
            included.add(memory)
            tokenBudget -= memTokens
        }
        if (included.isEmpty()) return ""
        return "Earlier conversation notes:\n- " + included.joinToString("\n- ")
    }

    fun decide(messages: List<ChatMessage>): PruneDecision {
        if (!isApproachingLimit(messages)) {
            return PruneDecision(shouldPrune = false)
        }

        val safeBudget = (MAX_PREFILL_TOKENS * SAFE_RATIO).toInt()

        val cleanMessages = messages.filterNot { msg ->
            msg is ChatMessage.Assistant &&
                    (msg.text?.startsWith("Error:") == true ||
                            msg.text?.startsWith("⚠️") == true)
        }

        val firstPair = findFirstMeaningfulPair(cleanMessages)

        val kept = mutableListOf<ChatMessage>()
        var runningTokens = 0

        if (firstPair != null) {
            kept.addAll(firstPair)
            runningTokens += estimateConversationTokens(firstPair)
        }

        val startIdx = if (firstPair != null) {
            cleanMessages.indexOf(firstPair.last()) + 1
        } else 0

        for (i in (cleanMessages.size - 1) downTo startIdx) {
            val msgTokens = estimateTokens(cleanMessages[i].displayText())
            if (runningTokens + msgTokens > safeBudget) break
            kept.add(cleanMessages[i])
            runningTokens += msgTokens
        }

        val sortedKept = kept.sortedBy { it.id }
        val keptIds = sortedKept.map { it.id }.toSet()
        val droppedMessages = messages.filter { it.id !in keptIds }
        val dropped = messages.size - sortedKept.size

        return PruneDecision(
            shouldPrune = dropped > 0,
            messagesToKeep = sortedKept,
            droppedMessages = droppedMessages.ifEmpty { null },
            droppedCount = dropped
        )
    }

    private fun findFirstMeaningfulPair(messages: List<ChatMessage>): List<ChatMessage>? {
        var i = 0
        while (i < messages.size - 1) {
            val user = messages[i]
            val assistant = messages[i + 1]
            if (user is ChatMessage.User && assistant is ChatMessage.Assistant) {
                val userText = (user.text ?: "").trim().lowercase()
                if (userText !in GREETINGS && userText.length > 3) {
                    return listOf(user, assistant)
                }
            }
            i++
        }
        val first = messages.firstOrNull() ?: return null
        val second = messages.getOrNull(1) ?: return null
        return listOf(first, second)
    }

    private fun ChatMessage.displayText(): String = when (this) {
        is ChatMessage.User -> text ?: ""
        is ChatMessage.Assistant -> text ?: ""
    }
}
