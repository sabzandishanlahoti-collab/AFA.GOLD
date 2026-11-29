package com.afa.gold.security

enum class DeviceBindingDecision {
    FIRST_BIND,
    SAME_DEVICE,
    DEVICE_MISMATCH,
    SUBSCRIPTION_REVOKED,
    INVALID_DEVICE
}

/**
 * Client-side mirror of the server's one-device rule.
 * The backend remains authoritative; this class never grants access by itself.
 */
object DeviceBindingPolicy {
    fun evaluate(
        registeredThumbprint: String?,
        presentedThumbprint: String,
        subscriptionRevoked: Boolean = false
    ): DeviceBindingDecision {
        if (subscriptionRevoked) return DeviceBindingDecision.SUBSCRIPTION_REVOKED
        if (!presentedThumbprint.matches(Regex("[a-f0-9]{64}"))) {
            return DeviceBindingDecision.INVALID_DEVICE
        }
        if (registeredThumbprint == null) return DeviceBindingDecision.FIRST_BIND
        if (!registeredThumbprint.matches(Regex("[a-f0-9]{64}"))) {
            return DeviceBindingDecision.INVALID_DEVICE
        }
        return if (registeredThumbprint == presentedThumbprint) {
            DeviceBindingDecision.SAME_DEVICE
        } else {
            DeviceBindingDecision.DEVICE_MISMATCH
        }
    }
}
