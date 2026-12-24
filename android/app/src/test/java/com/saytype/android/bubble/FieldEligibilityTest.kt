package com.saytype.android.bubble

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldEligibilityTest {
    private val message = FieldTraits(
        packageName = "com.chat",
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,
        password = false,
        dataSensitive = false,
        noPersonalizedLearning = false,
    )

    @Test
    fun ordinaryFieldsAreAccepted() {
        assertTrue(message.acceptsDictation)
        assertTrue(message.copy(inputType = 0).acceptsDictation)
        assertTrue(message.copy(inputType = InputType.TYPE_CLASS_NUMBER).acceptsDictation)
        assertTrue(message.copy(inputType = InputType.TYPE_CLASS_PHONE).acceptsDictation)
    }

    @Test
    fun passwordsAreRejectedByFlagOrInputType() {
        assertFalse(message.copy(password = true).acceptsDictation)
        listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        ).forEach { assertFalse(message.copy(inputType = it).acceptsDictation) }
    }

    @Test
    fun sensitiveFieldsAreRejected() {
        assertFalse(message.copy(dataSensitive = true).acceptsDictation)
        assertFalse(message.copy(noPersonalizedLearning = true).acceptsDictation)
    }

    @Test
    fun bankingAndPaymentAppsAreRejected() {
        assertFalse(message.copy(packageName = "viva.republica.toss").acceptsDictation)
        assertFalse(message.copy(packageName = "com.paypal.android.p2pmobile").acceptsDictation)
    }
}
