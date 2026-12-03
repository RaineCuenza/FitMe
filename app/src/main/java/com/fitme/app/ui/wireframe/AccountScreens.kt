package com.fitme.app.ui.wireframe

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitme.app.data.repository.AuthUser
import com.fitme.app.ui.components.FitMeLogo
import com.fitme.app.ui.viewmodel.AuthViewModel

@Composable
fun FitAccount(vm: AuthViewModel, user: AuthUser? = null, setupRequired: Boolean = false, onBack: (() -> Unit)? = null) {
    val operation by vm.operation.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf("login") }
    var name by rememberSaveable(user?.uid, user?.name) { mutableStateOf(user?.name.orEmpty()) }
    var email by rememberSaveable { mutableStateOf("") }
    // Passwords deliberately stay out of saved instance state and disk.
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val title = when {
        setupRequired -> "Account setup"
        user != null && !user.verified -> "Verify your email"
        user != null -> "Your account"
        mode == "register" -> "Create your account"
        mode == "reset" -> "Reset your password"
        else -> "Welcome"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FitMeLogo(modifier = Modifier.align(Alignment.CenterHorizontally), size = 112.dp)
        FitPageHeader(title, onBack = onBack)
        Text("Personal style, thoughtfully connected.", style = MaterialTheme.typography.titleLarge)
        when {
            setupRequired -> {
                Text("This installation needs Firebase configuration before accounts and AI analysis can work. Add app/google-services.json, enable Email/Password authentication, create Firestore, and follow README.md to configure App Check and AI Logic. Rebuild after setup.")
                Text("No demonstration login is enabled.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            user != null -> {
                Text(user.email)
                if (!user.verified) {
                    Text("Open the verification link in your email, then refresh below. Verification is required before accessing your private wardrobe and scans.")
                    Button(onClick = vm::refresh, enabled = !operation.busy) { Text("I have verified my email") }
                    TextButton(onClick = vm::verifyAgain, enabled = !operation.busy) { Text("Resend verification email") }
                } else if (!user.profileLoaded && user.profileError == null) {
                    CircularProgressIndicator()
                } else {
                    if (!user.profileReady) Text("Complete your profile to continue.")
                    OutlinedTextField(name, { name = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { vm.updateName(name) }, enabled = !operation.busy && name.isNotBlank()) { Text("Save profile") }
                    TextButton(onClick = { vm.reset(user.email) }, enabled = !operation.busy) { Text("Request password reset email") }
                    TextButton(onClick = vm::refresh, enabled = !operation.busy) { Text("Refresh account") }
                }
                user.profileError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = vm::signOut, enabled = !operation.busy) { Text("Log out") }
            }
            else -> {
                if (mode == "register") OutlinedTextField(name, { name = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it }, label = { Text("Email address") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                if (mode != "reset") {
                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                    if (mode == "register") OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Confirm password (8+ characters)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                }
                Button(onClick = {
                    when (mode) {
                        "register" -> vm.register(name, email, password, confirmation)
                        "reset" -> vm.reset(email)
                        else -> vm.login(email, password)
                    }
                }, enabled = !operation.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(when(mode) { "register" -> "Create account"; "reset" -> "Send reset email"; else -> "Log in" })
                }
                if (mode == "login") {
                    TextButton(onClick = { mode = "reset"; password = ""; vm.clearMessage() }, enabled = !operation.busy) { Text("Forgot password?") }
                }
                TextButton(onClick = {
                    mode = if (mode == "login") "register" else "login"
                    password = ""; confirmation = ""; vm.clearMessage()
                }, enabled = !operation.busy) { Text(if (mode == "login") "Create a new account" else "Back to login") }
            }
        }
        if (operation.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        operation.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        operation.notice?.let { Text(it) }
    }
}
