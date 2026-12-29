package ragini.mobile.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ragini.core.ApiException
import ragini.core.userMessage
import ragini.mobile.LocalAppState
import ragini.mobile.components.Card
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Field
import ragini.mobile.components.NoticeBox
import ragini.mobile.components.PasswordInput
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.TextInput
import ragini.mobile.components.TextLink
import ragini.mobile.connection.ConnectionState
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.connection.ConnectionDetails
import ragini.mobile.ui.connection.ConnectionModePicker
import ragini.mobile.ui.connection.ConnectionStatus

@Composable
fun LoginScreen() {
    val app = LocalAppState.current
    val scope = rememberCoroutineScope()
    val connection by app.connection.state.collectAsStateWithLifecycle()
    val notice by app.signedOutNotice.collectAsStateWithLifecycle()
    val connected = connection is ConnectionState.Ready

    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var conflict by remember { mutableStateOf(false) }
    var recoveryConfigured by remember { mutableStateOf(false) }
    var showForgot by remember { mutableStateOf(false) }
    val canSubmit = connected && !busy && username.isNotEmpty() && password.isNotEmpty()

    // "Forgot password?" only appears when the owner has set it up.
    LaunchedEffect(connected) {
        if (!connected) return@LaunchedEffect
        try {
            recoveryConfigured = app.api.auth.recoveryStatus().configured
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recoveryConfigured = false
        }
    }

    fun signIn(force: Boolean) {
        if (!canSubmit) return
        busy = true
        error = null
        scope.launch {
            try {
                app.login(username, password, force)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when {
                    // Signed in on another device: ask before signing it out.
                    e is ApiException && e.status == 409 -> conflict = true
                    e is ApiException && e.message == "Invalid credentials" ->
                        error = "Incorrect username or password"
                    else -> error = "Sign in failed: ${e.userMessage()}"
                }
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.Center,
    ) {
        Brand(Modifier.padding(bottom = Spacing.xl))

        if (!connected) {
            Card(Modifier.padding(bottom = Spacing.md)) { ConnectionStatus() }
        }

        Card {
            Text(text = "SIGN IN", style = RaginiText.label)
            Text(
                text = "Welcome back.",
                style = RaginiText.h1,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            Text(
                text = "Use your clinic account to continue.",
                color = RaginiColors.paperDim,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            notice?.let { NoticeBox(it, Modifier.padding(top = Spacing.md)) }

            Field("Username", Modifier.padding(top = Spacing.md)) {
                TextInput(
                    value = username,
                    onValueChange = { username = it },
                    placeholder = "admin",
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                )
            }
            Field("Password", Modifier.padding(top = Spacing.md)) {
                PasswordInput(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = "••••••••",
                    imeAction = ImeAction.Go,
                    keyboardActions = KeyboardActions(onGo = { signIn(force = false) }),
                )
            }
            error?.let { ErrorBox(it, Modifier.padding(top = Spacing.md)) }

            PrimaryButton(
                text = "Sign in",
                onClick = { signIn(force = false) },
                enabled = canSubmit,
                busy = busy,
                modifier = Modifier.padding(top = Spacing.lg).fillMaxWidth(),
            )
            if (recoveryConfigured) {
                TextLink(
                    text = "Forgot password?",
                    onClick = { showForgot = true },
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = Spacing.xs),
                )
            }
        }

        ConnectionFooter(connection, Modifier.padding(top = Spacing.xl))
    }

    ConfirmModal(
        visible = conflict,
        title = "Already signed in elsewhere",
        message = "This account is currently signed in on another device. Continue here " +
            "and that device will be signed out immediately.",
        confirmText = "Continue here",
        onConfirm = { signIn(force = true) },
        onClose = { conflict = false },
    )
    ForgotPasswordModal(
        visible = showForgot,
        initialUsername = username,
        onClose = { showForgot = false },
    )
}

@Composable
private fun Brand(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radius.md)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(RaginiColors.cardAlt, shape)
                .border(Dp.Hairline, RaginiColors.border2, shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "रा",
                style = RaginiText.h2.copy(fontSize = 20.sp, fontStyle = FontStyle.Italic),
                color = RaginiColors.accent,
            )
        }
        Column {
            Text(text = "Ragini Diagnostic", style = RaginiText.h2.copy(fontSize = 17.sp))
            Text(
                text = "ESTABLISHED 2007 · SIGRA, VARANASI",
                style = RaginiText.label.copy(fontSize = 10.5.sp),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** How the server is reached and where it is, with a way to change it. */
@Composable
private fun ConnectionFooter(state: ConnectionState, modifier: Modifier = Modifier) {
    val connection = LocalAppState.current.connection
    var showOptions by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state is ConnectionState.Ready) {
            Text(text = "Connected · ${state.route.label}", style = RaginiText.mute)
            Text(
                text = connection.serverAddress(state.route),
                style = RaginiText.mono.copy(fontSize = 11.sp),
                color = RaginiColors.paperMute,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        } else {
            Text(text = "Not connected", style = RaginiText.mute)
        }
        TextLink(
            text = if (showOptions) "Hide connection options" else "Change connection",
            onClick = { showOptions = !showOptions },
        )
        if (showOptions) {
            ConnectionModePicker()
            ConnectionDetails(Modifier.padding(top = Spacing.sm))
        }
    }
}
