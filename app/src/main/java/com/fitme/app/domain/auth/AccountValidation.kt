package com.fitme.app.domain.auth

object AccountValidation {
    fun email(value: String): String {
        val email = value.trim()
        require(email.length <= 254 && Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email)) {
            "Enter a valid email address."
        }
        return email
    }
    fun name(value: String): String {
        val name = value.trim()
        require(name.length in 1..80 && name.none { it.isISOControl() }) { "Enter a name between 1 and 80 characters." }
        return name
    }
    fun password(value: String, confirmation: String) {
        require(value.length in 8..128) { "Use a password between 8 and 128 characters." }
        require(value == confirmation) { "Passwords do not match." }
    }
}
