package com.onegoal.mcq.ui.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.onegoal.mcq.R
import com.onegoal.mcq.data.ai.AiError
import com.onegoal.mcq.data.ai.AiRepository
import com.onegoal.mcq.data.ai.AiResult
import com.onegoal.mcq.ui.components.McqTopBar
import com.onegoal.mcq.ui.theme.McqColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(val busy: Boolean = false, val error: AiError? = null, val done: Boolean = false)

class AiAuthViewModel(private val repository: AiRepository) : ViewModel() {
    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    fun submit(register: Boolean, name: String, email: String, phone: String, password: String) {
        if (_state.value.busy) return
        _state.value = AuthUiState(busy = true)
        viewModelScope.launch {
            val result = if (register) repository.register(name, email, phone, password) else repository.login(email, password)
            _state.value = when (result) {
                is AiResult.Ok -> AuthUiState(done = true)
                is AiResult.Failed -> AuthUiState(error = result.error)
            }
        }
    }
}

/** Sign in or create an account; AI Q/A free questions and credits belong to the account. */
@Composable
fun AiAuthScreen(viewModel: AiAuthViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var register by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var missing by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.done) { if (state.done) onDone() }

    Scaffold(
        topBar = {
            McqTopBar(
                title = stringResource(if (register) R.string.auth_register_title else R.string.auth_login_title),
                onNavigation = onBack,
                showBack = true,
            )
        },
        containerColor = McqColors.QuizBackground,
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        ) {
            val fieldModifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            if (register) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.auth_name)) }, singleLine = true, modifier = fieldModifier)
            }
            OutlinedTextField(
                email, { email = it },
                label = { Text(stringResource(R.string.auth_email)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = fieldModifier,
            )
            if (register) {
                OutlinedTextField(
                    phone, { phone = it },
                    label = { Text(stringResource(R.string.auth_phone)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = fieldModifier,
                )
            }
            OutlinedTextField(
                password, { password = it },
                label = { Text(stringResource(R.string.auth_password)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = fieldModifier,
            )

            val error = when {
                missing -> stringResource(R.string.auth_fill_all)
                state.error != null -> aiErrorText(state.error!!)
                else -> null
            }
            error?.let { Text(it, color = Color(0xFFC62828), modifier = Modifier.padding(bottom = 12.dp)) }

            Button(
                enabled = !state.busy,
                onClick = {
                    missing = email.isBlank() || password.isBlank() || (register && (name.isBlank() || phone.isBlank()))
                    if (!missing) viewModel.submit(register, name, email, phone, password)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Text(stringResource(if (register) R.string.auth_submit_register else R.string.auth_submit_login))
                }
            }
            TextButton(onClick = { register = !register; missing = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(if (register) R.string.auth_switch_to_login else R.string.auth_switch_to_register))
            }
        }
    }
}
