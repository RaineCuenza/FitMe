package com.fitme.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitme.app.FitMeApplication
import com.fitme.app.data.repository.operationMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AccountOperation(val busy: Boolean = false, val error: String? = null, val notice: String? = null)
class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as FitMeApplication).authRepository
    val state = repository.state
    private val mutableOperation = MutableStateFlow(AccountOperation())
    val operation = mutableOperation.asStateFlow()
    private var operationJob: kotlinx.coroutines.Job? = null
    private fun run(notice: String? = null, action: suspend () -> Unit) {
        if (mutableOperation.value.busy) return
        mutableOperation.value = AccountOperation(busy = true)
        operationJob = viewModelScope.launch {
            try { action(); mutableOperation.value = AccountOperation(notice = notice) }
            catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                mutableOperation.value = AccountOperation(error = operationMessage(e))
            }
        }
    }
    fun login(email: String, password: String) = run { repository.login(email, password) }
    fun register(name: String, email: String, password: String, confirmation: String) = run {
        repository.register(name, email, password, confirmation)
    }
    fun reset(email: String) = run("If an account exists for this email, you will receive password reset instructions.") { repository.resetPassword(email) }
    fun verifyAgain() = run("Verification email requested. Check your inbox and spam folder.") { repository.resendVerification() }
    fun refresh() = run { repository.refreshUser() }
    fun updateName(name: String) = run("Profile saved.") { repository.updateName(name) }
    fun clearMessage() { if (!mutableOperation.value.busy) mutableOperation.value = AccountOperation() }
    fun signOut() {
        operationJob?.cancel()
        mutableOperation.value = AccountOperation()
        run { repository.signOut() }
    }
}
