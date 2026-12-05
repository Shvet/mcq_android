package com.onegoal.mcq.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.onegoal.mcq.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.onegoal.mcq.ads.InterstitialAds
import com.onegoal.mcq.model.ContentItem
import com.onegoal.mcq.model.HomeSeeAll
import com.onegoal.mcq.model.HomeTarget
import com.onegoal.mcq.model.QuizNode
import com.onegoal.mcq.ui.AppViewModel
import com.onegoal.mcq.ui.appContainer
import com.onegoal.mcq.data.ai.AiSubjectDto
import com.onegoal.mcq.ui.ai.AiAskScreen
import com.onegoal.mcq.ui.ai.AiAskViewModel
import com.onegoal.mcq.ui.ai.AiAuthScreen
import com.onegoal.mcq.ui.ai.AiAuthViewModel
import com.onegoal.mcq.ui.ai.AiSubjectsScreen
import com.onegoal.mcq.ui.ai.AiSubjectsViewModel
import com.onegoal.mcq.ui.ai.BuyCreditsScreen
import com.onegoal.mcq.ui.ai.BuyCreditsViewModel
import com.onegoal.mcq.ui.bookmarks.BookmarksScreen
import com.onegoal.mcq.ui.home.HomeScreen
import com.onegoal.mcq.ui.home.HomeSectionsViewModel
import com.onegoal.mcq.ui.list.ContentListScreen
import com.onegoal.mcq.ui.list.ContentListViewModel
import com.onegoal.mcq.ui.pdf.PdfViewerScreen
import com.onegoal.mcq.ui.pdf.PdfViewerViewModel
import com.onegoal.mcq.ui.quiz.QuizListScreen
import com.onegoal.mcq.ui.quiz.QuizListViewModel
import com.onegoal.mcq.ui.quiz.QuizResultScreen
import com.onegoal.mcq.ui.quiz.QuizTestScreen
import com.onegoal.mcq.ui.quiz.QuizTestViewModel
import com.onegoal.mcq.ui.splash.SplashScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private object Routes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val BOOKMARKS = "bookmarks"
    const val LIST = "list/{item}"
    const val PDF = "pdf/{item}?section={section}&page={page}"
    const val QUIZ_LIST = "quiz-list/{node}"
    const val QUIZ_TEST = "quiz-test/{node}"
    const val QUIZ_RESULT = "quiz-result/{result}"
    const val ALL_PDFS = "all-pdfs"
    const val ALL_QUIZZES = "all-quizzes"
    const val AI = "ai"
    const val AI_LOGIN = "ai-login"
    const val AI_ASK = "ai-ask/{subject}"
    const val AI_CREDITS = "ai-credits"

    fun list(itemJson: String) = "list/${Uri.encode(itemJson)}"
    fun pdf(itemJson: String, section: Int, page: Int) = "pdf/${Uri.encode(itemJson)}?section=$section&page=$page"
    fun quizList(nodeJson: String) = "quiz-list/${Uri.encode(nodeJson)}"
    fun quizTest(nodeJson: String) = "quiz-test/${Uri.encode(nodeJson)}"
    fun quizResult(resultId: Long) = "quiz-result/$resultId"
    fun aiAsk(subjectJson: String) = "ai-ask/${Uri.encode(subjectJson)}"
}

@Composable
fun McqNavHost(
    appViewModel: AppViewModel,
    interstitialAds: InterstitialAds,
    onExit: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    val container = appContainer()
    val json: Json = container.json
    val scope = rememberCoroutineScope()
    val config by appViewModel.config.collectAsStateWithLifecycle()
    val bookmarkCount by appViewModel.bookmarkCount.collectAsStateWithLifecycle()
    val lastRead by appViewModel.lastRead.collectAsStateWithLifecycle()

    fun encode(item: ContentItem) = json.encodeToString(ContentItem.serializer(), item)

    fun openPdf(item: ContentItem, section: Int = 0, page: Int = 0) {
        scope.launch {
            val navigate = { navController.navigate(Routes.pdf(encode(item), section, page)) }
            if (appViewModel.registerPdfOpen()) interstitialAds.show(navigate) else navigate()
        }
    }

    fun openItem(item: ContentItem) {
        when {
            item.hasChildren -> navController.navigate(Routes.list(encode(item)))
            item.isPdf -> openPdf(item)
        }
    }

    fun encodeNode(node: QuizNode) = json.encodeToString(QuizNode.serializer(), node)

    fun decodeNode(value: String?): QuizNode? =
        value?.let { runCatching { json.decodeFromString(QuizNode.serializer(), it) }.getOrNull() }

    fun openQuiz(node: QuizNode) {
        if (node.hasChildren) {
            navController.navigate(Routes.quizList(encodeNode(node)))
        } else {
            navController.navigate(Routes.quizTest(encodeNode(node)))
        }
    }

    fun goHome() {
        navController.popBackStack(Routes.HOME, inclusive = false)
    }

    NavHost(navController = navController, startDestination = Routes.SPLASH) {
        composable(Routes.SPLASH) {
            SplashScreen(config = config) {
                interstitialAds.preload(config.interstitialAdUnitId)
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.SPLASH) { inclusive = true }
                }
            }
        }

        composable(Routes.HOME) {
            val pdfTitle = stringResource(R.string.home_section_pdfs)
            val quizTitle = stringResource(R.string.home_section_tests)
            val homeViewModel: HomeSectionsViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { HomeSectionsViewModel(container.repository, pdfTitle = pdfTitle, quizTitle = quizTitle) }
                },
            )
            HomeScreen(
                homeViewModel = homeViewModel,
                config = config,
                bookmarkCount = bookmarkCount,
                lastRead = lastRead,
                isLastReadHintShown = appViewModel::isLastReadHintShown,
                onLastReadHintShown = appViewModel::markLastReadHintShown,
                onOpenHomeItem = { item ->
                    when (val target = item.target) {
                        is HomeTarget.Pdf -> openItem(target.item)
                        is HomeTarget.Quiz -> openQuiz(target.node)
                        HomeTarget.None -> Unit
                    }
                },
                onSeeAll = { target ->
                    when (target) {
                        HomeSeeAll.AllPdfs -> navController.navigate(Routes.ALL_PDFS)
                        HomeSeeAll.AllQuizzes -> navController.navigate(Routes.ALL_QUIZZES)
                        is HomeSeeAll.PdfFolder -> openItem(target.item)
                        is HomeSeeAll.QuizFolder -> openQuiz(target.node)
                    }
                },
                onResume = { position -> openPdf(position.item, position.sectionIndex, position.page) },
                onBookmarks = { navController.navigate(Routes.BOOKMARKS) },
                onAskAi = { navController.navigate(Routes.AI) },
                onExit = onExit,
            )
        }

        composable(Routes.ALL_PDFS) {
            val viewModel: ContentListViewModel = viewModel(
                factory = viewModelFactory { initializer { ContentListViewModel(container.repository, parent = null) } },
            )
            ContentListScreen(
                title = stringResource(R.string.home_section_pdfs),
                viewModel = viewModel,
                config = config,
                onBack = { navController.popBackStack() },
                onHome = ::goHome,
                onOpenItem = ::openItem,
                isRoot = true,
            )
        }

        composable(Routes.ALL_QUIZZES) {
            val viewModel: QuizListViewModel = viewModel(
                factory = viewModelFactory { initializer { QuizListViewModel(container.repository, parent = null) } },
            )
            QuizListScreen(
                title = stringResource(R.string.home_section_tests),
                viewModel = viewModel,
                config = config,
                onBack = { navController.popBackStack() },
                onHome = ::goHome,
                onOpen = ::openQuiz,
            )
        }

        composable(Routes.BOOKMARKS) {
            val bookmarks by container.repository.bookmarks.collectAsStateWithLifecycle(initialValue = emptyList())
            BookmarksScreen(
                bookmarks = bookmarks,
                config = config,
                onOpen = { bookmark ->
                    container.repository.decodeItem(bookmark.itemJson)?.let { item ->
                        openPdf(item, bookmark.sectionIndex, bookmark.page)
                    }
                },
                onDelete = { bookmark -> scope.launch { container.repository.deleteBookmark(bookmark.id) } },
                onHome = ::goHome,
            )
        }

        composable(
            route = Routes.LIST,
            arguments = listOf(navArgument("item") { type = NavType.StringType }),
        ) { entry ->
            val item = entry.arguments?.getString("item")?.let { json.decodeFromString(ContentItem.serializer(), it) }
                ?: return@composable
            val viewModel: ContentListViewModel = viewModel(
                factory = viewModelFactory { initializer { ContentListViewModel(container.repository, parent = item) } },
            )
            ContentListScreen(
                title = item.title,
                viewModel = viewModel,
                config = config,
                onBack = { navController.popBackStack() },
                onHome = ::goHome,
                onOpenItem = ::openItem,
            )
        }

        composable(
            route = Routes.PDF,
            arguments = listOf(
                navArgument("item") { type = NavType.StringType },
                navArgument("section") { type = NavType.IntType; defaultValue = 0 },
                navArgument("page") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { entry ->
            val args = entry.arguments
            val item = args?.getString("item")?.let { json.decodeFromString(ContentItem.serializer(), it) }
                ?: return@composable
            val section = args.getInt("section")
            val page = args.getInt("page")
            val viewModel: PdfViewerViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        PdfViewerViewModel(
                            item = item,
                            initialSection = section,
                            initialPage = page,
                            repository = container.repository,
                            preferences = container.preferences,
                            fileCache = container.pdfFileCache,
                        )
                    }
                },
            )
            PdfViewerScreen(
                viewModel = viewModel,
                config = config,
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.QUIZ_LIST,
            arguments = listOf(navArgument("node") { type = NavType.StringType }),
        ) { entry ->
            val node = decodeNode(entry.arguments?.getString("node")) ?: return@composable
            val viewModel: QuizListViewModel = viewModel(
                factory = viewModelFactory { initializer { QuizListViewModel(container.repository, parent = node) } },
            )
            QuizListScreen(
                title = node.title,
                viewModel = viewModel,
                config = config,
                onBack = { navController.popBackStack() },
                onHome = ::goHome,
                onOpen = ::openQuiz,
            )
        }

        composable(
            route = Routes.QUIZ_TEST,
            arguments = listOf(navArgument("node") { type = NavType.StringType }),
        ) { entry ->
            val node = decodeNode(entry.arguments?.getString("node")) ?: return@composable
            val viewModel: QuizTestViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { QuizTestViewModel(container.repository, container.quizResults, node) }
                },
            )
            QuizTestScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onFinished = { resultId ->
                    // The result replaces the test, so Back from the result returns to the test list.
                    navController.navigate(Routes.quizResult(resultId)) {
                        popUpTo(Routes.QUIZ_TEST) { inclusive = true }
                    }
                },
            )
        }

        composable(
            route = Routes.QUIZ_RESULT,
            arguments = listOf(navArgument("result") { type = NavType.LongType }),
        ) { entry ->
            val result = entry.arguments?.getLong("result")?.let(container.quizResults::get)
            QuizResultScreen(
                result = result,
                config = config,
                onClose = { navController.popBackStack() },
                onRetake = {
                    val test = result?.test ?: return@QuizResultScreen
                    navController.navigate(Routes.quizTest(encodeNode(test))) {
                        popUpTo(Routes.QUIZ_RESULT) { inclusive = true }
                    }
                },
            )
        }
    

        composable(Routes.AI) {
            val viewModel: AiSubjectsViewModel = viewModel(
                factory = viewModelFactory { initializer { AiSubjectsViewModel(container.aiRepository) } },
            )
            AiSubjectsScreen(
                viewModel = viewModel,
                config = config,
                onBack = { navController.popBackStack() },
                onOpenSubject = { subject ->
                    navController.navigate(Routes.aiAsk(json.encodeToString(AiSubjectDto.serializer(), subject)))
                },
                onSignIn = { navController.navigate(Routes.AI_LOGIN) },
                onBuyCredits = { navController.navigate(Routes.AI_CREDITS) },
            )
        }

        composable(Routes.AI_LOGIN) {
            val viewModel: AiAuthViewModel = viewModel(
                factory = viewModelFactory { initializer { AiAuthViewModel(container.aiRepository) } },
            )
            AiAuthScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.AI_ASK,
            arguments = listOf(navArgument("subject") { type = NavType.StringType }),
        ) { entry ->
            val subject = entry.arguments?.getString("subject")
                ?.let { runCatching { json.decodeFromString(AiSubjectDto.serializer(), it) }.getOrNull() }
                ?: return@composable
            val viewModel: AiAskViewModel = viewModel(
                factory = viewModelFactory { initializer { AiAskViewModel(container.aiRepository, subject) } },
            )
            AiAskScreen(
                subject = subject,
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onBuyCredits = { navController.navigate(Routes.AI_CREDITS) },
                onSignIn = { navController.navigate(Routes.AI_LOGIN) },
            )
        }

        composable(Routes.AI_CREDITS) {
            val viewModel: BuyCreditsViewModel = viewModel(
                factory = viewModelFactory { initializer { BuyCreditsViewModel(container.aiRepository, container.billing) } },
            )
            BuyCreditsScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
        }
    }
}
