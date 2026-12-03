package com.fitme.app.data.scanner

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class AiRequestAccessTest {
    @Test fun attestationRejectionPreventsThePhotoRequest() = runTest {
        var uploaded = false
        val rejection = Exception("Error returned from API. code: 403 body: App attestation failed.")
        val failure = runCatching {
            withVerifiedAiAccess({ throw rejection }) { uploaded = true }
        }.exceptionOrNull()
        assertTrue(failure is AiAppCheckException)
        assertSame(rejection, failure?.cause)
        assertFalse(uploaded)
    }

    @Test fun emptyTokenPreventsThePhotoRequest() = runTest {
        var uploaded = false
        val failure = runCatching {
            withVerifiedAiAccess({ " " }) { uploaded = true }
        }.exceptionOrNull()
        assertTrue(failure is AiAppCheckException)
        assertFalse(uploaded)
    }

    @Test fun validAttestationAllowsExactlyOneRequest() = runTest {
        val steps = mutableListOf<String>()
        val result = withVerifiedAiAccess({ steps += "verify"; "test-only-token" }) {
            steps += "request"
            42
        }
        assertEquals(listOf("verify", "request"), steps)
        assertEquals(42, result)
    }

    @Test fun cancellationDuringVerificationDoesNotUploadOrBecomeAnAppCheckError() = runTest {
        var uploaded = false
        val cancellation = CancellationException("Cancelled by user")
        val failure = runCatching {
            withVerifiedAiAccess({ throw cancellation }) { uploaded = true }
        }.exceptionOrNull()
        assertSame(cancellation, failure)
        assertFalse(uploaded)
    }

    @Test fun verificationRespectsTheRequestDeadline() = runTest {
        var uploaded = false
        val failure = runCatching {
            withTimeout(100) {
                withVerifiedAiAccess({ awaitCancellation() }) { uploaded = true }
            }
        }.exceptionOrNull()
        assertTrue(failure is kotlinx.coroutines.TimeoutCancellationException)
        assertFalse(uploaded)
    }

    @Test fun modelFailureRetainsItsOriginalType() = runTest {
        val networkFailure = IOException("Connection closed")
        val failure = runCatching {
            withVerifiedAiAccess({ "test-only-token" }) { throw networkFailure }
        }.exceptionOrNull()
        assertSame(networkFailure, failure)
    }
}
