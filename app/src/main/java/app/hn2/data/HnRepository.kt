package app.hn2.data

import app.hn2.util.runSuspendCatching
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

class HnRepository(private val api: HnApi) {

    /** Stories seen in lists, so opening one can show it while a fresh copy loads. */
    private val stories = ConcurrentHashMap<Long, Story>()

    suspend fun stories(section: Section, limit: Int = 30): List<Story> = coroutineScope {
        val results = api.storyIds(section)
            .take(limit)
            .map { id -> async { runSuspendCatching { api.item(id) } } }
            .awaitAll()
        // A few missing stories don't matter, but if all failed the connection dropped: say so, or the
        // empty list would replace the stories already shown.
        if (results.isNotEmpty() && results.all { it.isFailure }) results.first().getOrThrow()
        results
            .mapNotNull { it.getOrNull() }
            .filter { !it.dead && !it.deleted }
            .onEach { stories[it.id] = it }
    }

    fun cachedStory(id: Long): Story? = stories[id]

    suspend fun story(id: Long): Story? = api.item(id)?.also { stories[id] = it }

    suspend fun commentTree(id: Long): AlgoliaItem = api.commentTree(id)
}

/**
 * Algolia doesn't return comments in HN's ranked order, so top-level comments are re-sorted by
 * [rankedKids], the story's `kids`, which are ranked.
 */
internal fun buildCommentTree(root: AlgoliaItem, rankedKids: List<Long>): List<Comment> {
    val rank = rankedKids.withIndex().associate { (index, id) -> id to index }
    return root.children
        .mapNotNull { it.toComment() }
        .sortedBy { rank[it.id] ?: Int.MAX_VALUE }
}

/** Drops deleted comments that have no surviving replies. */
private fun AlgoliaItem.toComment(): Comment? {
    val replies = children.mapNotNull { it.toComment() }
    if (author == null && text == null && replies.isEmpty()) return null
    return Comment(id = id, author = author, time = createdAt, html = text, children = replies)
}
