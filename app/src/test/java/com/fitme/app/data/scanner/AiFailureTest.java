package com.fitme.app.data.scanner;

import com.fitme.app.data.repository.OperationErrorKt;
import com.google.firebase.ai.type.QuotaExceededException;
import com.google.firebase.ai.type.ServerException;
import com.google.firebase.ai.type.UnknownException;
import java.net.UnknownHostException;
import org.junit.Test;
import static org.junit.Assert.*;

// Java can construct the SDK's JVM-public exceptions without mocking Firebase or networking.
public class AiFailureTest {
    @Test public void attestation403HasAnActionableDevelopmentMessage() {
        Exception failure = new AiAppCheckException(new Exception(
            "Error returned from API. code: 403 body: App attestation failed."));
        assertEquals(AiFailure.APP_CHECK_REJECTED, AiFailureKt.aiFailure(failure));
        assertTrue(AiFailureKt.aiFailureMessage(failure, true).contains("Register its debug token"));
        assertFalse(AiFailureKt.aiFailureMessage(failure, false).contains("debug token"));
        assertFalse(OperationErrorKt.operationMessage(failure).contains("AI analysis is unavailable"));
    }

    @Test public void appCheckBackoffDoesNotEncourageImmediateRetries() {
        Exception failure = new AiAppCheckException(new Exception("Too many attempts."));
        assertEquals(AiFailure.APP_CHECK_THROTTLED, AiFailureKt.aiFailure(failure));
        assertTrue(AiFailureKt.aiFailureMessage(failure, true).contains("wait before retrying"));
    }

    @Test public void networkFailureIsNotMisreportedAsAnUnregisteredToken() {
        Exception failure = new AiAppCheckException(new UnknownHostException("private-host"));
        assertEquals(AiFailure.NETWORK, AiFailureKt.aiFailure(failure));
        assertTrue(AiFailureKt.aiFailureMessage(failure, true).contains("internet connection"));
    }

    @Test public void sdkWrappedNetworkFailureHasAConnectionMessage() {
        Exception failure = new UnknownException("Something unexpected happened.", new UnknownHostException("private-host"));
        assertEquals(AiFailure.NETWORK, AiFailureKt.aiFailure(failure));
        assertTrue(OperationErrorKt.operationMessage(failure).contains("internet connection"));
    }

    @Test public void modelAndQuotaFailuresRemainDistinct() {
        assertEquals(AiFailure.MODEL_UNAVAILABLE, AiFailureKt.aiFailure(new ServerException(
            "models/unavailable-model is not found or is not supported for generateContent", null)));
        assertEquals(AiFailure.QUOTA, AiFailureKt.aiFailure(new QuotaExceededException("Quota exceeded", null)));
        assertEquals(AiFailure.PERMISSION_DENIED, AiFailureKt.aiFailure(new ServerException("PERMISSION_DENIED", null)));
    }

    @Test public void unrecognizedVerificationFailureDoesNotClaimThatRegistrationWasRejected() {
        Exception failure = new AiAppCheckException(new IllegalStateException("Provider is unavailable"));
        assertEquals(AiFailure.APP_CHECK_UNAVAILABLE, AiFailureKt.aiFailure(failure));
    }

    @Test public void diagnosticsAndUserMessagesExcludePrivateExceptionMessages() {
        String privateValue = "private-token-photo-preferences-response";
        Exception failure = new UnknownException(privateValue, new IllegalArgumentException(privateValue));
        String diagnostic = AiFailureKt.aiFailureDiagnostic(failure, AiRequestPhase.GENERATE);
        assertTrue(diagnostic.contains("phase=GENERATE"));
        assertTrue(diagnostic.contains("UnknownException -> IllegalArgumentException"));
        assertFalse(diagnostic.contains(privateValue));
        assertFalse(AiFailureKt.aiFailureMessage(failure, true).contains(privateValue));
    }
}
