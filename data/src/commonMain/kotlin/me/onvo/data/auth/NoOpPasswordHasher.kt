package me.onvo.data.auth

import me.onvo.domain.auth.PasswordHasher

/** Identity password hasher — v3 accepts plaintext passwords over TLS (RN-era client-side MD5 removed). */
class NoOpPasswordHasher : PasswordHasher {
    override fun hash(plaintext: String): String = plaintext
}
