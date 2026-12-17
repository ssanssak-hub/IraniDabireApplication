package com.example.persianfontkeyboard

/**
 * Hides secrets (tokens, passwords, Xtream credentials) before a report or link is shown/copied,
 * so a diagnose report can be shared safely.
 */
object SatRedact {
    private val param = Regex(
        "(?i)([?&;](?:token|access_token|auth|authorization|key|apikey|api_key|sig|signature|password|passwd|pwd|pass|secret|session|sessionid|hdnts|hdnea|username|user|login)=)[^&\\s\"'#]+"
    )
    private val userInfo = Regex("(?i)(https?://)[^/\\s:@]+:[^/\\s@]+@")
    private val xtream = Regex("(?i)(/(?:live|movie|series|timeshift)/)[^/\\s]+/[^/\\s]+/")
    private val header = Regex("(?im)^(\\s*(?:authorization|proxy-authorization|cookie|x-api-key)\\s*:\\s*).+$")

    fun clean(s: String): String {
        if (s.isEmpty()) return s
        return s
            .replace(userInfo, "$1***:***@")
            .replace(xtream, "$1***/***/")
            .replace(param, "$1***")
            .replace(header, "$1***")
    }
}
