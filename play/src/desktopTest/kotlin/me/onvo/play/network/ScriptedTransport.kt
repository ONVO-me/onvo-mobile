package me.onvo.play.network

import kotlinx.coroutines.awaitCancellation
import me.onvo.play.contract.PlayError

/** Answers requests from a script, by the last part of their path. */
class ScriptedTransport : PlayTransport {
    sealed interface Answer {
        class Status(
            val status: Int,
            val body: String,
            val setCookie: String? = null,
        ) : Answer

        class Failure(
            val error: PlayError,
        ) : Answer

        /** Stays open until the request is cancelled. */
        data object Never : Answer

        /** Follows once the test resolves it. */
        class Held(
            val release: OneShot<Unit>,
            val answer: Answer,
        ) : Answer
    }

    private val lock = Any()
    private val log = ArrayList<HTTPRequest>()
    private val answers = HashMap<String, List<Answer>>()

    /** The last answer of a path repeats. */
    fun on(
        path: String,
        vararg answers: Answer,
    ) = synchronized(lock) { this.answers[path] = answers.toList() }

    val requests: List<HTTPRequest> get() = synchronized(lock) { log.toList() }
    val paths: List<String> get() = requests.map { it.url.substringAfter("/v3/play/test/") }

    fun requests(path: String) = requests.filter { it.url.endsWith("/$path") }

    override suspend fun send(request: HTTPRequest): HTTPResponse = answer(next(request))

    private fun next(request: HTTPRequest): Answer = synchronized(lock) {
        log += request
        val path = request.url.substringAfterLast('/')
        val left = answers[path] ?: return refusal(404, "unscripted")
        if (left.size > 1) answers[path] = left.drop(1)
        left.first()
    }

    private suspend fun answer(answer: Answer): HTTPResponse = when (answer) {
        is Answer.Status -> HTTPResponse(answer.status, answer.body, answer.setCookie)
        is Answer.Failure -> throw answer.error
        Answer.Never -> awaitCancellation()
        is Answer.Held -> {
            answer.release.wait()
            answer(answer.answer)
        }
    }

    companion object {
        fun data(
            json: String,
            status: Int = 200,
            setCookie: String? = null,
        ) = Answer.Status(status, """{"data":$json}""", setCookie)

        fun refusal(
            status: Int,
            code: String,
            details: String = "null",
            setCookie: String? = null,
        ) = Answer.Status(status, """{"error":{"code":"$code","message":"","details":$details}}""", setCookie)
    }
}
