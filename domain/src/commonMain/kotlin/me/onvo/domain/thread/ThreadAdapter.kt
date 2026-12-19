package me.onvo.domain.thread

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostThread

/**
 * Generic wire/domain node input for [ThreadAdapter].
 *
 * Keeps [isRoot] nullable so tri-state root detection (`true` / `false` / `null`
 * for legacy responses) matches iOS `Core/Models/Thread.swift`.
 */
data class ThreadNode<T>(
    val id: String,
    val postId: String?,
    val parentId: String? = null,
    val isRoot: Boolean? = null,
    val isAnonymous: Boolean = false,
    val embeddedQuestion: T? = null,
    val embeddedQuestionId: String? = null,
    val value: T,
)

/**
 * A reply ordered by iterative cycle-safe DFS with its visual nesting [depth],
 * capped at [ThreadAdapter.MAX_REPLY_DEPTH].
 */
data class OrderedReply<T>(
    val item: T,
    val depth: Int,
)

/**
 * Assembled Q -> A -> replies thread structure.
 */
data class AssembledThread<T>(
    val postId: String,
    val question: T?,
    val answer: T,
    val replies: ImmutableList<T> = persistentListOf(),
    val orderedReplies: ImmutableList<OrderedReply<T>> = persistentListOf(),
    val answerIsRoot: Boolean? = true,
    val answerId: String,
) {
    /**
     * Bookmarks can include several individual comments in the same post, so
     * non-root cards key on `"message-$answerId"` rather than [postId].
     */
    val stableId: String
        get() = if (answerIsRoot == false) "message-$answerId" else postId
}

/**
 * Pure KMP port of iOS `Core/Models/Thread.swift` (`Thread` + `ThreadAdapter`):
 * - Root detection (`isRoot == true`, rejecting lists that explicitly mark all rows `isRoot == false`)
 * - Legacy heuristic when `isRoot` is absent (`knownAnswerId` -> answer to anonymous ask -> non-anon root)
 * - Iterative, cycle-safe DFS `orderReplies` capped at depth 2 (safe for 2000+ deep chains)
 * - Feed card deduplication and optimistic `insertReply`
 */
object ThreadAdapter {
    const val MAX_REPLY_DEPTH: Int = 2

    /**
     * Builds a feed/list card from a single answer node (replies fetched lazily).
     */
    fun <T> singleCard(row: ThreadNode<T>): AssembledThread<T> =
        AssembledThread(
            postId = row.postId ?: row.id,
            question = row.embeddedQuestion,
            answer = row.value,
            replies = persistentListOf(),
            orderedReplies = persistentListOf(),
            answerIsRoot = row.isRoot,
            answerId = row.id,
        )

    /**
     * Produces one stable card per post from a feed page, skipping non-root rows,
     * empty post ids, and duplicate post ids.
     */
    fun <T> cards(nodes: List<ThreadNode<T>>): List<AssembledThread<T>> {
        val seen = HashSet<String>()
        val result = ArrayList<AssembledThread<T>>()
        for (row in nodes) {
            val postId = row.postId
            if (row.isRoot == false || postId.isNullOrEmpty() || !seen.add(postId)) continue
            result.add(singleCard(row))
        }
        return result
    }

    /**
     * Assembles a full thread from a flat list of thread messages.
     *
     * Mirrors iOS `ThreadAdapter.thread(from:knownAnswerId:)`:
     * 1. Prefer the row explicitly marked `isRoot == true`.
     * 2. If none is marked `true`, fail unless every row has `isRoot == null` (legacy API).
     * 3. Legacy fallback order: [knownAnswerId] -> non-anonymous reply to a parentless
     *    anonymous question -> first parentless non-anonymous message.
     */
    fun <T> assemble(
        nodes: List<ThreadNode<T>>,
        knownAnswerId: String? = null,
    ): AssembledThread<T>? {
        val answerNode: ThreadNode<T> =
            nodes.firstOrNull { it.isRoot == true }
                ?: run {
                    if (!nodes.all { it.isRoot == null }) return null
                    knownAnswerId?.let { id -> nodes.firstOrNull { it.id == id } }
                        ?: run {
                            val ask = nodes.firstOrNull { it.isAnonymous && it.parentId == null }
                            if (ask != null) {
                                nodes.firstOrNull { it.parentId == ask.id && !it.isAnonymous }
                            } else {
                                null
                            }
                        }
                        ?: nodes.firstOrNull { it.parentId == null && !it.isAnonymous }
                        ?: return null
                }

        val questionNode =
            nodes.firstOrNull {
                it.id == answerNode.parentId &&
                    it.parentId == null &&
                    it.postId == answerNode.postId &&
                    it.id != answerNode.id
            }
        val question: T? = questionNode?.value ?: answerNode.embeddedQuestion
        val questionId: String? = questionNode?.id ?: answerNode.embeddedQuestionId

        val seen = HashSet<String>()
        seen.add(answerNode.id)
        if (questionId != null) seen.add(questionId)

        val replyNodes = nodes.filter { it.postId == answerNode.postId && seen.add(it.id) }
        val ordered = orderReplies(rootId = answerNode.id, replies = replyNodes)

        return AssembledThread(
            postId = answerNode.postId ?: answerNode.id,
            question = question,
            answer = answerNode.value,
            replies = replyNodes.map { it.value }.toPersistentList(),
            orderedReplies = ordered.toPersistentList(),
            answerIsRoot = answerNode.isRoot,
            answerId = answerNode.id,
        )
    }

    /**
     * Traverses [replies] iteratively so deep conversations cannot exhaust the stack.
     * Orphaned branches promote to depth 0 (comment level), never to the post, and
     * cycles terminate deterministically without duplicating nodes.
     */
    fun <T> orderReplies(
        rootId: String,
        replies: List<ThreadNode<T>>,
        maxDepth: Int = MAX_REPLY_DEPTH,
    ): List<OrderedReply<T>> {
        if (replies.isEmpty()) return emptyList()
        val effectiveMaxDepth = maxDepth.coerceAtLeast(0)
        val replyIds = replies.mapTo(HashSet(replies.size)) { it.id }
        val children = HashMap<String, MutableList<ThreadNode<T>>>()
        for (reply in replies) {
            val parent = reply.parentId?.takeIf { it in replyIds } ?: rootId
            children.getOrPut(parent) { mutableListOf() }.add(reply)
        }

        val seen = HashSet<String>(replies.size)
        val ordered = ArrayList<OrderedReply<T>>(replies.size)
        val stack = ArrayDeque<Pair<ThreadNode<T>, Int>>()

        fun visit(start: ThreadNode<T>) {
            stack.addLast(start to 0)
            while (stack.isNotEmpty()) {
                val (reply, depth) = stack.removeLast()
                if (!seen.add(reply.id)) continue
                ordered.add(OrderedReply(item = reply.value, depth = depth))
                val kids = children[reply.id]
                if (kids != null) {
                    val nextDepth = minOf(effectiveMaxDepth, depth + 1)
                    for (i in kids.lastIndex downTo 0) {
                        stack.addLast(kids[i] to nextDepth)
                    }
                }
            }
        }

        children[rootId]?.forEach { visit(it) }
        for (leftover in replies) {
            if (leftover.id !in seen) visit(leftover)
        }
        return ordered
    }

    /**
     * Maps a domain [Post] to a [ThreadNode], allowing an optional tri-state
     * [isRootOverride] when adapting legacy payloads where `is_root` is omitted.
     */
    fun Post.toThreadNode(isRootOverride: Boolean? = this.isRoot): ThreadNode<Post> =
        ThreadNode(
            id = id,
            postId = threadId,
            parentId = replyToId,
            isRoot = isRootOverride,
            isAnonymous = isAnonymous,
            embeddedQuestion = question,
            embeddedQuestionId = question?.id,
            value = this,
        )

    /**
     * Assembles a [PostThread] from flat domain [Post] rows using [assemble] and
     * cycle-safe DFS ordering for [PostThread.replies].
     */
    fun threadFromPosts(
        posts: List<Post>,
        knownAnswerId: String? = null,
        legacyUnmarked: Boolean = false,
    ): PostThread? {
        val nodes =
            posts.map { post ->
                post.toThreadNode(isRootOverride = if (legacyUnmarked) null else post.isRoot)
            }
        val assembled = assemble(nodes = nodes, knownAnswerId = knownAnswerId) ?: return null
        val root =
            if (assembled.question != null && assembled.answer.question == null) {
                assembled.answer.copy(question = assembled.question)
            } else {
                assembled.answer
            }
        return PostThread(
            root = root,
            replies = assembled.orderedReplies.map { it.item }.toPersistentList(),
        )
    }

    /**
     * Returns cycle-safe depth-capped replies for a [PostThread].
     */
    fun orderedReplies(
        thread: PostThread,
        maxDepth: Int = MAX_REPLY_DEPTH,
    ): List<OrderedReply<Post>> =
        orderedReplies(rootId = thread.root.id, replies = thread.replies, maxDepth = maxDepth)

    /**
     * Returns cycle-safe depth-capped replies for a [rootId] and flat [replies] list.
     */
    fun orderedReplies(
        rootId: String,
        replies: List<Post>,
        maxDepth: Int = MAX_REPLY_DEPTH,
    ): List<OrderedReply<Post>> =
        orderReplies(
            rootId = rootId,
            replies = replies.map { it.toThreadNode() },
            maxDepth = maxDepth,
        )

    /**
     * Deduplicates feed posts to one root card per thread id.
     */
    fun cardsFromPosts(posts: List<Post>): List<Post> =
        cards(posts.map { it.toThreadNode() }).map { it.answer }

    /**
     * Inserts an optimistic/confirmed [reply] into [thread], bumping the direct
     * parent's `replyCount` (either root or a parent reply) and ignoring duplicates
     * or mismatched threads. Mirrors iOS `Thread.insertReply(_:)`.
     */
    fun insertReply(
        thread: PostThread,
        reply: Post,
    ): PostThread {
        val threadPostId = thread.root.threadId ?: thread.root.id
        if (reply.threadId != threadPostId ||
            reply.id == thread.root.id ||
            reply.id == thread.root.question?.id ||
            thread.replies.any { it.id == reply.id }
        ) {
            return thread
        }
        var updatedRoot = thread.root
        val updatedReplies = thread.replies.toMutableList()
        if (reply.replyToId == thread.root.id) {
            updatedRoot =
                updatedRoot.copy(
                    engagement = updatedRoot.engagement.copy(
                        replyCount = updatedRoot.engagement.replyCount + 1,
                    ),
                )
        } else {
            val parentIdx = updatedReplies.indexOfFirst { it.id == reply.replyToId }
            if (parentIdx >= 0) {
                val parent = updatedReplies[parentIdx]
                updatedReplies[parentIdx] =
                    parent.copy(
                        engagement = parent.engagement.copy(
                            replyCount = parent.engagement.replyCount + 1,
                        ),
                    )
            }
        }
        updatedReplies.add(reply)
        return thread.copy(
            root = updatedRoot,
            replies = updatedReplies.toPersistentList(),
        )
    }
}
