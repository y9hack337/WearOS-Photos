package `fun`.hack337.photos.presentation

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.wear.compose.material.*
import androidx.wear.remote.interactions.RemoteActivityHelper
import coil.compose.AsyncImage
import coil.request.ImageRequest
import `fun`.hack337.photos.data.PhotoItem
import `fun`.hack337.photos.data.PhotoRepository
import `fun`.hack337.photos.data.SyncManager
import `fun`.hack337.photos.presentation.theme.GooglePhotosTheme
import `fun`.hack337.photos.presentation.ui.ZoomableImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Sync
import androidx.wear.compose.material.ScalingLazyColumn
import androidx.wear.compose.material.ScalingLazyColumnDefaults
import androidx.wear.compose.material.rememberScalingLazyListState
import androidx.wear.compose.material.ScalingLazyListAnchorType

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GooglePhotosTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    NavHost(navController, startDestination = "main") {
        composable("main") {
            MainScreen(
                onPhotoClick = { photoId ->
                    val encodedId = URLEncoder.encode(photoId, StandardCharsets.UTF_8.toString())
                    navController.navigate("detail/$encodedId")
                }
            )
        }
        composable("detail/{photoId}") { backStackEntry ->
            val encodedId = backStackEntry.arguments?.getString("photoId")
            if (encodedId != null) {
                val decodedId = URLDecoder.decode(encodedId, StandardCharsets.UTF_8.toString())
                DetailScreen(photoId = decodedId, onBack = { navController.popBackStack() })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainScreen(onPhotoClick: (String) -> Unit) {
    val context = LocalContext.current
    val repository = remember { PhotoRepository(context) }
    val syncManager = remember { SyncManager() }
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 2 })

    var photos by remember { mutableStateOf(emptyList<PhotoItem>()) }
    var isLoading by remember { mutableStateOf(true) }
    var syncStatus by remember { mutableStateOf("Готов") }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val cached = repository.getCachedPhotos()
            withContext(Dispatchers.Main) {
                photos = cached
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(10_000)
            val savedUrl = repository.albumUrl
            if (!savedUrl.isNullOrEmpty()) {
                try {
                    withContext(Dispatchers.IO) {
                        repository.syncPhotos(savedUrl) { status, currentList ->
                            scope.launch(Dispatchers.Main) {
                                syncStatus = status
                                photos = currentList
                            }
                        }
                    }
                } catch (e: Exception) { Log.e("AutoSync", "Error", e) }
            }
        }
    }

    Scaffold(timeText = { TimeText() }) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            if (page == 0) {
                SettingsScreen(
                    sessionId = syncManager.sessionId,
                    status = syncStatus,
                    onSyncClick = {
                        syncStatus = "Ожидание..."
                        val url = "https://wearos.hack337.fun/input/${syncManager.sessionId}"
                        val intent = Intent(Intent.ACTION_VIEW).setData(Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
                        RemoteActivityHelper(context).startRemoteActivity(intent)
                        syncManager.connectToWebSocket { receivedUrl ->
                            scope.launch {
                                syncStatus = "Загрузка..."
                                isLoading = true
                                repository.albumUrl = receivedUrl
                                try {
                                    withContext(Dispatchers.IO) {
                                        repository.syncPhotos(receivedUrl) { status, currentList ->
                                            scope.launch(Dispatchers.Main) {
                                                syncStatus = status
                                                photos = currentList
                                            }
                                        }
                                    }
                                    syncStatus = "Готово"
                                } catch (e: Exception) { syncStatus = "Ошибка" }
                                finally { isLoading = false }
                            }
                        }
                    }
                )
            } else {
                GalleryGrid(photos, isLoading, onPhotoClick)
            }
        }
    }
}

@Composable
fun SettingsScreen(sessionId: String, status: String, onSyncClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colors.background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Настройки", style = MaterialTheme.typography.title2)
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onSyncClick, modifier = Modifier.fillMaxWidth(0.8f)) {
            Row {
                Icon(imageVector = Icons.Default.Sync, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Синхр.")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = status, style = MaterialTheme.typography.caption2, color = Color.Gray, textAlign = TextAlign.Center)
    }
}

@Composable
fun GalleryGrid(photos: List<PhotoItem>, isLoading: Boolean, onPhotoClick: (String) -> Unit) {
    val listState = rememberScalingLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (isLoading && photos.isEmpty()) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else if (photos.isEmpty()) {
            Text("Нет фото.\nСвайп вправо ->", modifier = Modifier.align(Alignment.Center), textAlign = TextAlign.Center)
        } else {
            val chunkedPhotos = remember(photos) { photos.chunked(3) }
            ScalingLazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 20.dp),
                scalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 0.5f, edgeAlpha = 0.4f, minElementHeight = 0.2f),
                anchorType = ScalingLazyListAnchorType.ItemCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .onRotaryScrollEvent {
                        coroutineScope.launch { listState.scrollBy(it.verticalScrollPixels * 0.5f) }
                        true
                    }
                    .focusRequester(focusRequester)
                    .focusable()
            ) {
                items(chunkedPhotos) { rowPhotos ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 0.5.dp), horizontalArrangement = Arrangement.Center) {
                        rowPhotos.forEach { photo ->
                            val request = remember(photo.id) {
                                ImageRequest.Builder(context)
                                    .data(File(photo.previewPath))
                                    .size(200)
                                    .crossfade(true)
                                    .build()
                            }
                            AsyncImage(
                                model = request,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(66.dp).padding(0.5.dp).clip(RoundedCornerShape(12.dp)).clickable { onPhotoClick(photo.id) }
                            )
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) {
            delay(300)
            runCatching { focusRequester.requestFocus() }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(photoId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { PhotoRepository(context) }
    val photos = remember { repository.getCachedPhotos() }

    val initialIndex = photos.indexOfFirst { it.id == photoId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { photos.size })

    var currentScale by remember { mutableFloatStateOf(1f) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(pagerState.currentPage) { currentScale = 1f }
    LaunchedEffect(currentScale) {
        if (currentScale < 1.05f && (currentScale < 0.99f || currentScale > 1.01f)) {
            delay(200)
            currentScale = 1f
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val isSwipeEnabled = currentScale > 0.99f && currentScale < 1.01f

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = isSwipeEnabled,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(1),
                snapAnimationSpec = spring(
                    stiffness = Spring.StiffnessHigh,
                    dampingRatio = Spring.DampingRatioNoBouncy
                )
            )
        ) { page ->
            val isCurrentPage = page == pagerState.currentPage
            val scaleToRender = if (isCurrentPage) currentScale else 1f

            if (page < photos.size) {
                ZoomableImage(
                    previewPath = photos[page].previewPath,
                    fullPath = photos[page].fullPath,
                    isVisible = isCurrentPage,
                    scale = scaleToRender,
                    onScaleChange = { newScale -> if (isCurrentPage) currentScale = newScale },
                    focusRequester = focusRequester
                )
            }
        }

        Button(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).padding(top = 24.dp, start = 34.dp).size(34.dp),
            colors = ButtonDefaults.buttonColors(backgroundColor = Color.Black.copy(alpha = 0.5f), contentColor = Color.White),
            shape = CircleShape
        ) {
            Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
        }
    }
}