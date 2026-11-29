package com.afa.gold.security

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceBindingPolicyTest {
    private val deviceA = "a".repeat(64)
    private val deviceB = "b".repeat(64)

    @Test fun firstActivationBindsTheFirstDevice() {
        assertEquals(DeviceBindingDecision.FIRST_BIND, DeviceBindingPolicy.evaluate(null, deviceA))
    }

    @Test fun sameDeviceCanReconnect() {
        assertEquals(DeviceBindingDecision.SAME_DEVICE, DeviceBindingPolicy.evaluate(deviceA, deviceA))
    }

    @Test fun anotherDeviceIsRejected() {
        assertEquals(DeviceBindingDecision.DEVICE_MISMATCH, DeviceBindingPolicy.evaluate(deviceA, deviceB))
    }

    @Test fun revokedSubscriptionIsRejectedBeforeDeviceMatch() {
        assertEquals(
            DeviceBindingDecision.SUBSCRIPTION_REVOKED,
            DeviceBindingPolicy.evaluate(deviceA, deviceA, subscriptionRevoked = true)
        )
    }

    @Test fun malformedThumbprintIsRejected() {
        assertEquals(DeviceBindingDecision.INVALID_DEVICE, DeviceBindingPolicy.evaluate(null, "1234"))
    }
}
