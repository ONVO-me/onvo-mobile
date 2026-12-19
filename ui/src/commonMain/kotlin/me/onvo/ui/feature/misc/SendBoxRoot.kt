package me.onvo.ui.feature.misc

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.ui.feature.generic.categoryTitle
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.profile.User
import me.onvo.core.result.AppResult
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.ImagePicker
import me.onvo.presentation.feature.misc.*
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.onvoText
import me.onvo.ui.feature.home.AudienceOptions
import me.onvo.ui.feature.home.PostContentRender
import me.onvo.ui.feature.home.PostHeader
import me.onvo.ui.feature.home.audienceLabel
import me.onvo.ui.feature.media.preparePostPhoto
import me.onvo.ui.theme.OnvoTheme
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Focused native composer; all publication modes share the same retry-safe attachment draft. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendBoxRoot(
    toUserId: String?,
    replyToPostId: String?,
    onClose: () -> Unit,
    onDrawClicked: () -> Unit = {},
    onCodeClicked: () -> Unit = {},
    quotePostId: String? = null,
    inboxMessageId: String? = null,
    threadId: String? = null,
    initialTool: String? = null,
    onPublished: (String?) -> Unit = { onClose() },
    onMessageSent: () -> Unit = onClose,
    viewModel: SendBoxViewModel = koinViewModel(),
    userRepository: UserRepository = koinInject(),
    imagePicker: ImagePicker = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val me by userRepository.currentUser.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val snackbar = remember { SnackbarHostState() }
    var showCatalog by remember { mutableStateOf(false) }
    var showTopics by remember { mutableStateOf(false) }
    var showAudience by remember { mutableStateOf(false) }
    var preparingPhoto by remember { mutableStateOf(false) }
    var recipient by remember(toUserId) { mutableStateOf<User?>(null) }
    LaunchedEffect(toUserId) {
        if (toUserId != null) {
            val result = userRepository.fetchUser(id = toUserId)
            if (result is AppResult.Success) recipient = result.value
        }
    }
    val failureText = onvoText("Couldn't send. Your draft is saved; try again.", "تعذّر الإرسال. مسودتك محفوظة؛ حاول مرة أخرى.")
    val photoError = onvoText("Couldn't open this image. Choose another photo.", "تعذّر فتح الصورة. اختر صورة أخرى.")
    fun pickPhoto() {
        if (preparingPhoto || state.isSending) return
        keyboard?.hide()
        scope.launch {
            preparingPhoto = true
            try {
                val path = imagePicker.pickFromGallery()
                if (path != null) viewModel.onIntent(SendBoxContract.Intent.MediaBytesSelected(preparePostPhoto(path), false))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { snackbar.showSnackbar(photoError) }
            finally { preparingPhoto = false }
        }
    }
    val target = remember(toUserId, replyToPostId, quotePostId, inboxMessageId, threadId) {
        when {
            quotePostId != null -> ComposeTarget(ComposeKind.Quote, quotePostId, threadId)
            inboxMessageId != null -> ComposeTarget(ComposeKind.Answer, inboxMessageId)
            replyToPostId != null -> ComposeTarget(ComposeKind.Comment, replyToPostId, threadId)
            toUserId != null -> ComposeTarget(ComposeKind.Question, toUserId)
            else -> ComposeTarget(ComposeKind.Post)
        }
    }
    LaunchedEffect(me?.user) { viewModel.onIntent(SendBoxContract.Intent.ViewerChanged(me?.user)) }
    LaunchedEffect(target) { viewModel.onIntent(SendBoxContract.Intent.Configure(target)); if (initialTool == null) focus.requestFocus() }
    LaunchedEffect(initialTool) {
        if (target.kind == ComposeKind.Comment) return@LaunchedEffect
        when (initialTool) {
            "photo" -> pickPhoto()
        }
    }
    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            SendBoxContract.Effect.Sent -> onClose()
            SendBoxContract.Effect.MessageSent -> onMessageSent()
            is SendBoxContract.Effect.Published -> onPublished(effect.postId)
            is SendBoxContract.Effect.Error -> scope.launch { snackbar.showSnackbar(failureText) }
        }
    }
    val title = when (target.kind) {
        ComposeKind.Post -> onvoText("New post", "منشور جديد")
        ComposeKind.Quote -> onvoText("Quote post", "اقتباس منشور")
        ComposeKind.Comment -> onvoText("Reply", "رد")
        ComposeKind.Answer -> onvoText("Answer", "الإجابة")
        ComposeKind.Question -> onvoText("Ask a question", "اسأل سؤالًا")
    }
    val busy = state.isSending || preparingPhoto
    Box(Modifier.fillMaxSize().background(OnvoTheme.colors.background).safeDrawingPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, enabled = !busy) {
                    Icon(Icons.Filled.Close, onvoText("Close", "إغلاق"), tint = OnvoTheme.colors.onSurface)
                }
                Text(title, modifier = Modifier.weight(1f), style = OnvoTheme.typography.titleMedium)
                Button(onClick = { keyboard?.hide(); viewModel.onIntent(SendBoxContract.Intent.Submit) },
                    enabled = state.canSend && !preparingPhoto, shape = RoundedCornerShape(50)) {
                    if (state.isSending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(if (target.kind == ComposeKind.Question) onvoText("Send", "إرسال") else onvoText("Post", "نشر"))
                }
            }
            HorizontalDivider(color = OnvoTheme.colors.threadBorder)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (state.sourceLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (target.kind == ComposeKind.Question) recipient?.let { person ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(person.avatarUrl, null, modifier = Modifier.size(32.dp).clip(CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Text("@${person.username}", style = OnvoTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr), color = OnvoTheme.colors.onSurfaceVariant)
                    }
                }
                state.source?.let { source ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(OnvoTheme.colors.surface).padding(12.dp)) {
                        PostHeader(source, onAuthorClick = {})
                        Spacer(Modifier.height(8.dp))
                        PostContentRender(source.content, messageId = source.id)
                    }
                    Spacer(Modifier.height(20.dp))
                }
                Row(verticalAlignment = Alignment.Top) {
                    AsyncImage(model = if (state.isAnonymous) "https://onvo.me/media/profile/user.jpg" else me?.user?.avatarUrl,
                        contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(OnvoTheme.colors.surfaceVariant))
                    Spacer(Modifier.width(12.dp))
                    BasicTextField(
                        value = state.text,
                        onValueChange = { viewModel.onIntent(SendBoxContract.Intent.TextChanged(it)) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f).heightIn(min = 160.dp).focusRequester(focus),
                        textStyle = OnvoTheme.typography.bodyLarge.copy(color = OnvoTheme.colors.onSurface, textDirection = TextDirection.Content, textAlign = TextAlign.Start),
                        cursorBrush = SolidColor(OnvoTheme.colors.accent),
                        decorationBox = { inner ->
                            Box {
                                if (state.text.isEmpty()) Text(
                                    if (target.kind == ComposeKind.Post) onvoText("Share something with onvo…", "شارك شيئًا مع onvo…")
                                    else if (target.kind == ComposeKind.Quote) onvoText("Add your thoughts…", "أضف رأيك…")
                                    else if (target.kind == ComposeKind.Question) onvoText("Write your question…", "اكتب سؤالك…")
                                    else onvoText("Write your reply…", "اكتب ردك…"),
                                    style = OnvoTheme.typography.bodyLarge, color = OnvoTheme.colors.onSurfaceVariant)
                                inner()
                            }
                        },
                    )
                }
                val selection = state.recommendation
                if (selection != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        CatalogLabel(selection, Modifier.weight(1f))
                        IconButton({ viewModel.onIntent(SendBoxContract.Intent.MediaCleared) }, enabled = !busy) {
                            Icon(Icons.Filled.Close, onvoText("Remove attachment", "إزالة المرفق"))
                        }
                    }
                } else if (state.hasAttachment) {
                    Box(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        AsyncImage(model = state.mediaBytes ?: state.mediaPath, contentDescription =
                            if (state.isDrawing) onvoText("Your drawing", "رسمتك") else onvoText("Selected photo", "الصورة المختارة"),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 280.dp).clip(RoundedCornerShape(16.dp)))
                        IconButton(onClick = { viewModel.onIntent(SendBoxContract.Intent.MediaCleared) }, enabled = !busy,
                            modifier = Modifier.align(Alignment.TopEnd).background(OnvoTheme.colors.background, CircleShape)) {
                            Icon(Icons.Filled.Close, onvoText("Remove attachment", "إزالة المرفق"))
                        }
                    }
                }
                if (target.kind == ComposeKind.Quote && !state.sourceLoading && state.source?.visibility != PostVisibility.Public) {
                    Text(onvoText("This post is no longer available to quote.", "هذا المنشور غير متاح للاقتباس الآن."), color = OnvoTheme.colors.error)
                }
                if (state.error != null) {
                    if (state.source == null && target.kind in listOf(ComposeKind.Quote, ComposeKind.Comment)) {
                        Text(onvoText("Couldn't load the original post.", "تعذّر تحميل المنشور الأصلي."), color = OnvoTheme.colors.error)
                        TextButton(onClick = { viewModel.onIntent(SendBoxContract.Intent.RetrySource) }, enabled = !busy && !state.sourceLoading) { Text(onvoText("Retry", "إعادة المحاولة")) }
                    } else Text(failureText, color = OnvoTheme.colors.error, modifier = Modifier.padding(top = 12.dp))
                }
            }
            if (target.kind == ComposeKind.Post) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        TextButton(enabled = !busy, onClick = { showTopics = true }) {
                            Icon(Icons.AutoMirrored.Filled.Label, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(state.category?.let { categoryTitle(it) } ?: onvoText("Topic · Auto", "الموضوع · تلقائي"))
                        }
                        DropdownMenu(expanded = showTopics, onDismissRequest = { showTopics = false }) {
                            (listOf<PostCategory?>(null) + PostCategory.featured).forEach { category ->
                                DropdownMenuItem(text = { Text(category?.let { categoryTitle(it) } ?: onvoText("Automatic", "تلقائي")) },
                                    onClick = {
                                        viewModel.onIntent(SendBoxContract.Intent.CategoryChanged(category))
                                        showTopics = false
                                    })
                            }
                        }
                    }
                    TextButton(onClick = { showAudience = true }, enabled = !busy) {
                        Icon(when (state.visibility) {
                            PostVisibility.Private -> Icons.Filled.Lock
                            PostVisibility.Followers -> Icons.Filled.Group
                            PostVisibility.Public -> Icons.Filled.Public
                        }, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(audienceLabel(state.visibility))
                    }
                }
            }
            HorizontalDivider(color = OnvoTheme.colors.threadBorder)
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (target.kind in listOf(ComposeKind.Post, ComposeKind.Answer, ComposeKind.Question)) {
                    IconButton(enabled = !busy, onClick = { keyboard?.hide(); showCatalog = true }) {
                        Icon(Icons.Filled.LibraryMusic, onvoText("Movies and songs", "الأفلام والأغاني"), tint = OnvoTheme.colors.onSurfaceVariant)
                    }
                }
                if (target.kind != ComposeKind.Comment) {
                    IconButton(enabled = !busy, onClick = { pickPhoto() } ) {
                        if (preparingPhoto) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.AddPhotoAlternate, onvoText("Add photo", "إضافة صورة"), tint = OnvoTheme.colors.onSurfaceVariant)
                    }
                }
                IconButton(enabled = !busy, onClick = onCodeClicked) {
                    Icon(Icons.Filled.Code, onvoText("Attach code", "إرفاق كود"), tint = OnvoTheme.colors.onSurfaceVariant)
                }
                if (target.kind == ComposeKind.Question || target.kind == ComposeKind.Comment) {
                    Switch(checked = state.isAnonymous, enabled = !busy,
                        onCheckedChange = { viewModel.onIntent(SendBoxContract.Intent.AnonymousToggled) })
                    Text(if (state.isAnonymous) onvoText("Anonymous", "مجهول") else onvoText("Your name", "باسمك"),
                        style = OnvoTheme.typography.labelSmall, modifier = Modifier.padding(start = 6.dp))
                }
                Spacer(Modifier.weight(1f))
                Text("${state.text.length}/${target.textLimit}", style = OnvoTheme.typography.labelSmall,
                    color = if (state.text.length >= target.textLimit) OnvoTheme.colors.error else OnvoTheme.colors.onSurfaceVariant)
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp))
    }
    if (showCatalog) CatalogSheet(onClose = { showCatalog = false }) {
        viewModel.onIntent(SendBoxContract.Intent.Recommend(it))
        showCatalog = false
    }
    if (showAudience) ModalBottomSheet(onDismissRequest = { showAudience = false }, containerColor = OnvoTheme.colors.background) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(onvoText("Who can see this post?", "من يمكنه رؤية المنشور؟"), style = OnvoTheme.typography.titleMedium)
            AudienceOptions(state.visibility, allowFollowers = true, onSelected = { viewModel.onIntent(SendBoxContract.Intent.AudienceChanged(it)); showAudience = false })
        }
    }
}
