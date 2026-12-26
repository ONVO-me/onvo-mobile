package me.onvo.core.net

/** The addresses of this build: the live ones, unless a Gradle property names a test server. */
data class OnvoHosts(
    /** Root of the API, with a slash at the end and without `v3/`. */
    val api: String = "https://api.onvo.me/",
    /** Where links lead, without a slash at the end. */
    val site: String = "https://onvo.me",
    /**
     * A server on this very device may stand in for the site and the CDN, without HTTPS. Only for
     * debug builds.
     */
    val allowsLocal: Boolean = false,
) {
    /**
     * Whether this address belongs to our CDN. Published files lie there, and uploads go there with
     * a permit that nobody else may see.
     */
    fun isCdn(address: String): Boolean {
        val url = WebAddress.parse(address) ?: return false
        if (url.hasCredentials) return false
        val host = url.host.lowercase()
        if (allowsLocal && url.scheme == "http" && host in local) return true
        return url.scheme == "https" && url.port == null && (host in cdn || host.endsWith(".cdn.oblien.com"))
    }

    /** Whether this address is a page of the site itself. */
    fun isSite(address: String): Boolean {
        val own = WebAddress.parse(site) ?: return false
        val url = WebAddress.parse(address) ?: return false
        return url.isOn(own) && (url.scheme == "https" || (allowsLocal && url.scheme == own.scheme))
    }

    private companion object {
        val cdn = setOf("cdn.onvo.me", "cdn.oblien.com")
        val local = setOf("127.0.0.1", "localhost")
    }
}
