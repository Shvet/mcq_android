package com.onegoal.mcq.ui.ai

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.onegoal.mcq.ui.components.MarkdownText
import java.io.File
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.onegoal.mcq.R
import com.onegoal.mcq.data.ai.AiAnswerDto
import com.onegoal.mcq.data.ai.AiError
import com.onegoal.mcq.data.ai.AiRepository
import com.onegoal.mcq.data.ai.AiResult
import com.onegoal.mcq.data.ai.AiSubjectDto
import com.onegoal.mcq.data.ai.BalanceDto
import com.onegoal.mcq.ui.components.McqTopBar
import com.onegoal.mcq.ui.components.PullRefresh
import com.onegoal.mcq.ui.theme.McqColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AiAskUiState(
    val answers: List<AiAnswerDto> = emptyList(),
    val balance: BalanceDto? = null,
    val asking: Boolean = false,
    val error: AiError? = null,
    val needsCredits: Boolean = false,
    val needsLogin: Boolean = false,
    val refreshing: Boolean = false,
    /** Photo the user attached to the next question; kept until an answer comes back. */
    val draftImage: Uri? = null,
)

/** One subject's AI Q/A: earlier answers (kept newest first, shown oldest at the top) and asking for a new one. */
class AiAskViewModel(private val repository: AiRepository, private val subject: AiSubjectDto) : ViewModel() {
    private val _state = MutableStateFlow(AiAskUiState())
    val state: StateFlow<AiAskUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { loadHistory() }
        refreshBalance()
    }

    private suspend fun loadHistory() {
        (repository.history(subject.id) as? AiResult.Ok)?.let { history ->
            _state.update { it.copy(answers = (it.answers + history.value).distinctBy(AiAnswerDto::id)) }
        }
    }

    /** Pull to refresh: reloads earlier answers and the balance. */
    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        refreshBalance()
        viewModelScope.launch {
            loadHistory()
            _state.update { it.copy(refreshing = false) }
        }
    }

    fun refreshBalance() {
        viewModelScope.launch {
            (repository.balance() as? AiResult.Ok)?.let { b -> _state.update { it.copy(balance = b.value) } }
        }
    }

    fun attachImage(uri: Uri?) = _state.update { it.copy(draftImage = uri) }

    /** Asks with the typed [question] and the attached photo, if any; with neither the AI picks a question. */
    fun ask(question: String?, withImage: Boolean = true) {
        if (_state.value.asking) return
        val image = if (withImage) _state.value.draftImage else null
        _state.update { it.copy(asking = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.ask(subject.id, question, image)) {
                is AiResult.Ok -> _state.update { current ->
                    val answer = result.value.data
                    current.copy(
                        asking = false,
                        draftImage = if (image != null) null else current.draftImage,
                        answers = if (answer != null) listOf(answer) + current.answers else current.answers,
                        balance = result.value.balance ?: current.balance,
                    )
                }
                is AiResult.Failed -> _state.update { current ->
                    when (val error = result.error) {
                        is AiError.NoCredits -> current.copy(asking = false, needsCredits = true, balance = error.balance ?: current.balance)
                        AiError.NeedsLogin -> current.copy(asking = false, needsLogin = true)
                        else -> current.copy(asking = false, error = error)
                    }
                }
            }
        }
    }

    fun dismissCredits() = _state.update { it.copy(needsCredits = false) }

    fun consumeError() = _state.update { it.copy(error = null) }

    fun consumeLogin() = _state.update { it.copy(needsLogin = false) }
}

@Composable
fun AiAskScreen(
    subject: AiSubjectDto,
    viewModel: AiAskViewModel,
    onBack: () -> Unit,
    onBuyCredits: () -> Unit,
    onSignIn: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var question by rememberSaveable { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    var zoomImage by rememberSaveable { mutableStateOf<String?>(null) }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshBalance()
        onPauseOrDispose {}
    }
    val errorText = state.error?.let { aiErrorText(it) }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            snackbar.showSnackbar(errorText)
            viewModel.consumeError()
        }
    }
    LaunchedEffect(state.needsLogin) {
        if (state.needsLogin) {
            viewModel.consumeLogin()
            snackbar.showSnackbar(context.getString(R.string.ai_session_expired))
            onSignIn()
        }
    }
    // Item 0 is the bottom of the reversed list: jump there for a new answer or while one is coming.
    LaunchedEffect(state.answers.firstOrNull()?.id, state.asking) {
        if (state.answers.isNotEmpty() || state.asking) listState.animateScrollToItem(0)
    }

    Scaffold(
        topBar = { McqTopBar(title = subject.name, onNavigation = onBack, showBack = true) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = McqColors.QuizBackground,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                state.balance?.let { BalancePills(it, Modifier.weight(1f)) } ?: Box(Modifier.weight(1f))
                TextButton(onClick = onBuyCredits) { Text(stringResource(R.string.ai_buy_credits)) }
            }

            PullRefresh(isRefreshing = state.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.weight(1f)) {
                // Chat order: oldest at the top, newest at the bottom next to the input. The list is
                // kept newest first and drawn reversed, so it starts at the bottom like a chat.
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (state.asking) {
                        item(key = "thinking") {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                Text(stringResource(R.string.ai_thinking), modifier = Modifier.padding(start = 10.dp))
                            }
                        }
                    }
                    if (state.answers.isEmpty() && !state.asking) {
                        item(key = "empty") {
                            Text(
                                stringResource(R.string.ai_empty_answers),
                                color = Color(0xFF6B7280),
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                            )
                        }
                    }
                    items(state.answers, key = { it.id }) { AnswerCard(it, onImageClick = { url -> zoomImage = url }) }
                }
            }

            HorizontalDivider()
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Button(
                    enabled = !state.asking,
                    onClick = { viewModel.ask(null, withImage = false) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(stringResource(R.string.ai_get_question))
                }
                state.draftImage?.let { uri ->
                    DraftImage(uri, enabled = !state.asking, onRemove = { viewModel.attachImage(null) })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    AttachImageButton(enabled = !state.asking, onPicked = viewModel::attachImage)
                    OutlinedTextField(
                        value = question,
                        onValueChange = { if (it.length <= 2000) question = it },
                        placeholder = {
                            Text(stringResource(if (state.draftImage != null) R.string.ai_image_hint else R.string.ai_ask_hint))
                        },
                        maxLines = 4,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = !state.asking && (question.isNotBlank() || state.draftImage != null),
                        onClick = {
                            viewModel.ask(question)
                            question = ""
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.ai_ask_send))
                    }
                }
            }
        }
    }

    zoomImage?.let { url -> ImageViewer(url, onDismiss = { zoomImage = null }) }

    if (state.needsCredits) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCredits,
            title = { Text(stringResource(R.string.ai_no_credits_title)) },
            text = { Text(stringResource(R.string.ai_no_credits_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissCredits()
                    onBuyCredits()
                }) { Text(stringResource(R.string.ai_buy_credits)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissCredits) { Text(stringResource(R.string.ai_not_now)) } },
        )
    }
}

/** The question (with the user's photo, if any), and the answer hidden until tapped so the user can think first. */
@Composable
private fun AnswerCard(item: AiAnswerDto, onImageClick: (String) -> Unit) {
    var showAnswer by rememberSaveable(item.id) { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SelectionContainer {
            Column(Modifier.padding(14.dp)) {
                Text(stringResource(R.string.ai_question_label), fontSize = 12.sp, color = McqColors.TimeBlue, fontWeight = FontWeight.SemiBold)
                item.imageUrl?.let { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = stringResource(R.string.ai_attached_image),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onImageClick(url) },
                    )
                }
                if (item.question.isNotBlank()) {
                    MarkdownText(item.question, modifier = Modifier.padding(top = 4.dp), onImageClick = onImageClick)
                }
                AnimatedVisibility(visible = showAnswer) {
                    Column(
                        Modifier
                            .padding(top = 12.dp)
                            .fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.ai_answer_label), fontSize = 12.sp, color = McqColors.Correct, fontWeight = FontWeight.SemiBold)
                        MarkdownText(item.answer.orEmpty(), modifier = Modifier.padding(top = 4.dp), onImageClick = onImageClick)
                    }
                }
            }
        }
        if (!showAnswer) {
            TextButton(onClick = { showAnswer = true }, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                Text(stringResource(R.string.ai_show_answer))
            }
        }
    }
}

/** Gallery (system photo picker, no permission needed) or camera, for a photo of the question. */
@Composable
private fun AttachImageButton(enabled: Boolean, onPicked: (Uri) -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        cameraUri?.takeIf { saved }?.let(onPicked)
    }

    Box {
        IconButton(enabled = enabled, onClick = { menu = true }) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = stringResource(R.string.ai_attach_image))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ai_pick_gallery)) },
                leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                onClick = {
                    menu = false
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ai_take_photo)) },
                leadingIcon = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                onClick = {
                    menu = false
                    val uri = newCameraUri(context)
                    cameraUri = uri
                    runCatching { camera.launch(uri) }
                },
            )
        }
    }
}

/** A file in cache/ai-camera (shared through the app's FileProvider) for the camera app to write to. */
private fun newCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "ai-camera").apply { mkdirs() }
    // Keep only the latest few photos.
    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
    val file = File(dir, "question-${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
private fun DraftImage(uri: Uri, enabled: Boolean, onRemove: () -> Unit) {
    Box(Modifier.padding(top = 8.dp)) {
        AsyncImage(
            model = uri,
            contentDescription = stringResource(R.string.ai_attached_image),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
        if (enabled) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(24.dp)
                    .background(Color(0x99000000), CircleShape),
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.ai_remove_image),
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** Shows an image full screen; tap anywhere or Back to close. */
@Composable
private fun ImageViewer(url: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.ai_close_image), tint = Color.White)
            }
        }
    }
}
