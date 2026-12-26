package me.onvo.feature.auth.signin

/** Advice while a new password is typed. Only the length is a rule, everything else is a hint. */
enum class PasswordStrength { None, Short, Weak, Good, Strong;

    companion object {
        private const val MINIMUM = 8
        private const val LONG = 12
        private const val VERY_LONG = 16
        private const val FEW_LETTERS = 4

        private val common = listOf(
            "password", "passwort", "qwerty", "azerty", "12345678", "87654321", "11111111", "00000000",
            "iloveyou", "letmein", "welcome", "football", "dragon", "onvo",
        )

        /** [known] is what others can guess: the username and the mail address. */
        fun of(password: String, known: List<String> = emptyList()): PasswordStrength {
            if (password.isEmpty()) return None
            if (password.length < MINIMUM) return Short
            val lower = password.lowercase()
            val guesses = common + known.flatMap { it.lowercase().split('@', '.', '_', '-', '+') }.filter { it.length >= FEW_LETTERS }
            // What is left once the parts that everybody tries first are gone.
            val rest = guesses.fold(lower) { left, guess -> left.replace(guess, "") }
            if (rest.length < FEW_LETTERS || rest.all(Char::isDigit) || lower.toSet().size < FEW_LETTERS || isRun(lower)) return Weak
            val kinds = listOf(
                password.any(Char::isLowerCase),
                password.any(Char::isUpperCase),
                password.any(Char::isDigit),
                password.any { !it.isLetterOrDigit() },
            ).count { it }
            val points = kinds +
                (if (rest.length >= LONG) 2 else 0) +
                (if (rest.length >= VERY_LONG) 1 else 0)
            return when {
                points >= 5 || (points >= 4 && password.length >= LONG) -> Strong
                points >= 2 -> Good
                else -> Weak
            }
        }

        /** abcdefgh, 98765432 */
        private fun isRun(text: String): Boolean {
            val steps = text.zipWithNext { a, b -> b - a }.toSet()
            return steps.size == 1 && steps.first() in -1..1
        }
    }
}
