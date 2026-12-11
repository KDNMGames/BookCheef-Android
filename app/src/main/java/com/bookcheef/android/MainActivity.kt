package com.bookcheef.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class BookPalette(val ink: Color, val panel: Color, val panelLight: Color, val gold: Color, val goldLight: Color, val muted: Color, val cream: Color, val plum: Color)
private val DarkPalette = BookPalette(Color(0xFF100E16), Color(0xFF1B1722), Color(0xFF26202D), Color(0xFFC6A36A), Color(0xFFF1D79E), Color(0xFFB7AD9F), Color(0xFFF4F0E8), Color(0xFF49365D))
private val LightPalette = BookPalette(Color(0xFFF7F4EE), Color(0xFFFFFFFF), Color(0xFFECE5D9), Color(0xFF98713A), Color(0xFF765324), Color(0xFF746D63), Color(0xFF29251F), Color(0xFFE8DCCB))
private val LocalBookPalette = staticCompositionLocalOf { DarkPalette }
private val EditorialPublicDomainCoverIds = emptySet<String>()

private fun normalizeCatalogSearch(value: String): String =
    value.lowercase().replace('ё', 'е')
        .replace(Regex("[^a-zа-я0-9\\s-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun switchCatalogKeyboardLayout(value: String): String {
    val en = "qwertyuiopasdfghjklzxcvbnm"
    val ru = "йцукенгшщзфывапролдячсмить"
    return value.map { char ->
        val low = char.lowercaseChar()
        val enIndex = en.indexOf(low)
        val ruIndex = ru.indexOf(low)
        when {
            enIndex >= 0 -> ru[enIndex]
            ruIndex >= 0 -> en[ruIndex]
            else -> char
        }
    }.joinToString("")
}
private val Ink: Color @Composable get() = LocalBookPalette.current.ink
private val Panel: Color @Composable get() = LocalBookPalette.current.panel
private val PanelLight: Color @Composable get() = LocalBookPalette.current.panelLight
private val Gold: Color @Composable get() = LocalBookPalette.current.gold
private val GoldLight: Color @Composable get() = LocalBookPalette.current.goldLight
private val Muted: Color @Composable get() = LocalBookPalette.current.muted
private val Cream: Color @Composable get() = LocalBookPalette.current.cream
private val Plum: Color @Composable get() = LocalBookPalette.current.plum

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(16, 14, 22)
        window.navigationBarColor = android.graphics.Color.rgb(16, 14, 22)
        setContent {
            val prefs = getSharedPreferences("bookcheef_preferences", MODE_PRIVATE)
            var themeMode by remember { mutableStateOf(prefs.getString("theme_mode", "system") ?: "system") }
            BookCheefTheme(themeMode) {
                BookCheefApp(themeMode = themeMode, onThemeMode = {
                    themeMode = it
                    prefs.edit().putString("theme_mode", it).apply()
                })
            }
        }
    }
}

@Composable
private fun BookCheefTheme(themeMode: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) { "light" -> false; "dark" -> true; else -> systemDark }
    val palette = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) darkColorScheme(primary = palette.gold, onPrimary = palette.ink, secondary = palette.plum, background = palette.ink, surface = palette.panel, onSurface = palette.cream, onBackground = palette.cream, error = Color(0xFFFF8B91))
        else lightColorScheme(primary = palette.gold, onPrimary = Color.White, secondary = palette.plum, background = palette.ink, surface = palette.panel, onSurface = palette.cream, onBackground = palette.cream, error = Color(0xFFB3261E))
    CompositionLocalProvider(LocalBookPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = Typography(
            headlineLarge = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
            titleLarge = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
        ), content = content)
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun BookCheefApp(themeMode: String, onThemeMode: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val api = remember { BookCheefApi(context) }
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf(api.hasSession() || api.hasCompletedLogin()) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var loadingReader by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var books by remember { mutableStateOf<List<BookItem>>(emptyList()) }
    var collections by remember { mutableStateOf<List<BookCollection>>(emptyList()) }
    var selected by remember { mutableStateOf<BookItem?>(null) }
    var selectedAuthor by remember { mutableStateOf<AuthorProfile?>(null) }
    var authorProfiles by remember { mutableStateOf(emptyList<AuthorProfile>()) }
    var readingData by remember { mutableStateOf(BookReadResult()) }
    val readerScrollState = rememberScrollState()
    var downloaded by remember { mutableStateOf(setOf<String>()) }
    var tab by remember { mutableStateOf("catalog") }
    var search by remember { mutableStateOf("") }
    val preferences = remember { context.getSharedPreferences("bookcheef_preferences", android.content.Context.MODE_PRIVATE) }
    var textScale by remember { mutableFloatStateOf(preferences.getFloat("text_scale", 1.0f).coerceIn(0.85f, 1.8f)) }
    var selectedGenre by remember { mutableStateOf("Все жанры") }
    var selectedAge by remember { mutableStateOf("Любой возраст") }
    var sortMode by remember { mutableStateOf("Рейтинг") }
    var genreMenuExpanded by remember { mutableStateOf(false) }
    var ageMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var storageBytes by remember { mutableLongStateOf(api.downloadedSizeBytes()) }

    fun loadCatalog() {
        scope.launch {
            busy = true
            error = ""
            try {
                books = api.catalog()
                collections = api.catalogCollections()
                authorProfiles = api.authorProfiles()
                downloaded = api.downloadedIds()
            } catch (e: Exception) {
                error = e.message ?: "Не удалось загрузить каталог"
            }
            busy = false
        }
    }

    LaunchedEffect(session) { if (session) loadCatalog() }

    if (!session) {
        AuthScreen(
            email = email,
            onEmail = { email = it },
            password = password,
            onPassword = { password = it },
            register = register,
            onToggleMode = { register = !register; error = "" },
            busy = busy,
            error = error,
            onSubmit = {
                scope.launch {
                    busy = true
                    error = ""
                    try {
                        api.authenticate(email.trim(), password, register)
                        session = api.hasSession()
                        if (!session && register) error = "Аккаунт создан. Подтвердите почту, затем войдите."
                    } catch (e: Exception) {
                        error = e.message ?: "Ошибка авторизации"
                    }
                    busy = false
                }
            }
        )
    } else if (selectedAuthor != null) {
        AuthorProfileScreen(
            profile = selectedAuthor!!,
            books = books.filter { it.author.trim() == selectedAuthor!!.authorName },
            onBack = { selectedAuthor = null },
            onOpenBook = { book -> selectedAuthor = null; selected = book; readingData = BookReadResult() }
        )
    } else if (selected != null) {
        ReaderScreen(
            book = selected!!,
            data = readingData,
            loading = loadingReader,
            scrollState = readerScrollState,
            textScale = textScale,
            onBack = {
                val bookId = selected!!.id
                scope.launch {
                    try { api.saveReadingProgress(bookId, JSONObject().put("scrollY", readerScrollState.value)) } catch (_: Exception) {}
                    selected = null
                    readingData = BookReadResult()
                    loadingReader = false
                }
            }
        )
        LaunchedEffect(selected?.id) {
            val book = selected ?: return@LaunchedEffect
            readingData = BookReadResult()
            loadingReader = true
            error = ""
            try {
                readingData = api.readBook(book.id, book.isFree)
                // Progress sync is optional: an unapplied history migration must not block reading.
                val progress = try { api.readingProgress(book.id) } catch (_: Exception) { JSONObject() }
                withFrameNanosCompat()
                withFrameNanosCompat()
                readerScrollState.scrollTo(progress.optInt("scrollY", 0).coerceAtLeast(0))
            } catch (e: Exception) {
                readingData = BookReadResult(text = "Не удалось открыть книгу.\n\n" + (e.message ?: "Проверьте подключение и доступ к книге."))
            } finally {
                loadingReader = false
            }
        }
        LaunchedEffect(selected?.id, readingData.text) {
            snapshotFlow { readerScrollState.value }
                .drop(1)
                .debounce(900)
                .collect { position ->
                    val bookId = selected?.id ?: return@collect
                    if (readingData.text.isNotBlank() || readingData.interactiveContent != null) {
                        try { api.saveReadingProgress(bookId, JSONObject().put("scrollY", position)) } catch (_: Exception) {}
                    }
                }
        }
    } else {
        Scaffold(
            containerColor = Ink,
            topBar = {
                BookCheefHeader(
                    title = when (tab) {
                        "account" -> "Личный кабинет"
                        "downloads" -> "Моя библиотека"
                        else -> "Книжная галерея"
                    },
                    onLogout = { api.logout(); session = false; selected = null }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Panel, contentColor = Cream) {
                    NavigationBarItem(
                        selected = tab == "catalog",
                        onClick = { tab = "catalog" },
                        icon = { Icon(Icons.Default.Book, null) },
                        label = { Text("Каталог") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = GoldLight, selectedTextColor = GoldLight, indicatorColor = Plum, unselectedIconColor = Muted, unselectedTextColor = Muted)
                    )
                    NavigationBarItem(
                        selected = tab == "downloads",
                        onClick = { tab = "downloads" },
                        icon = { Icon(Icons.Default.Download, null) },
                        label = { Text("Офлайн") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = GoldLight, selectedTextColor = GoldLight, indicatorColor = Plum, unselectedIconColor = Muted, unselectedTextColor = Muted)
                    )
                    NavigationBarItem(
                        selected = tab == "account",
                        onClick = { tab = "account" },
                        icon = { Icon(Icons.Default.Person, null) },
                        label = { Text("Аккаунт") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = GoldLight, selectedTextColor = GoldLight, indicatorColor = Plum, unselectedIconColor = Muted, unselectedTextColor = Muted)
                    )
                }
            }
        ) { padding ->
            when (tab) {
                "account" -> AccountScreen(
                    api = api,
                    onMergeComplete = { error = "Аккаунты объединены. Основной профиль обновлён." },
                    email = api.currentEmail(),
                    textScale = textScale,
                    themeMode = themeMode,
                    onThemeMode = onThemeMode,
                    downloadedCount = downloaded.size,
                    storageBytes = storageBytes,
                    onTextScale = { textScale = it; preferences.edit().putFloat("text_scale", it).apply() },
                    onReset = { textScale = 1f; preferences.edit().putFloat("text_scale", 1f).apply() },
                    onLogout = { api.logout(); session = false }
                )
                else -> {
                    val shown = if (tab == "downloads") books.filter { downloaded.contains(it.id) } else books
                    val searchVariants = listOf(
                        normalizeCatalogSearch(search),
                        normalizeCatalogSearch(switchCatalogKeyboardLayout(search))
                    ).filter { it.isNotBlank() }
                    val filteredBase = shown.filter { book ->
                        (selectedGenre == "Все жанры" || book.genre == selectedGenre) &&
                        (selectedAge == "Любой возраст" || book.age == selectedAge) &&
                        (searchVariants.isEmpty() || searchVariants.any { query ->
                            val haystack = normalizeCatalogSearch(
                                listOf(book.title, book.author, book.description, book.genre, book.series)
                                    .plus(book.searchTags).joinToString(" ")
                            )
                            haystack.contains(query) || query.split(Regex("\\s+")).filter { it.isNotBlank() }.all { haystack.contains(it) }
                        })
                    }
                    val filtered = when (sortMode) {
                        "Название" -> filteredBase.sortedBy { it.title.lowercase() }
                        "Сначала бесплатные" -> filteredBase.sortedByDescending { it.isFree }
                        else -> filteredBase
                    }
                    val topBooks = books.sortedWith(compareByDescending<BookItem> { if (it.likes + it.dislikes > 0) it.likes.toDouble() / (it.likes + it.dislikes) else 0.0 }.thenByDescending { it.likes + it.dislikes }).take(4)
                    val topAuthors = books.filter { it.author.isNotBlank() }.groupBy { it.author }.entries
                        .sortedByDescending { it.value.size }.take(4).map { it.key to it.value.size }
                    val genres = listOf("Все жанры") + books.map { it.genre }.filter { it.isNotBlank() }.distinct().sorted()
                    val ages = listOf("Любой возраст") + books.map { it.age }.filter { it.isNotBlank() }.distinct().sorted()
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        if (tab == "catalog") {
                            Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                                OutlinedTextField(
                                    value = search,
                                    onValueChange = { search = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    placeholder = { Text("Найти книгу или автора…", color = Muted) },
                                    leadingIcon = { Icon(Icons.Default.MenuBook, null, tint = Gold) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = Gold,
                                        unfocusedBorderColor = Gold.copy(alpha = .35f),
                                        focusedTextColor = Cream,
                                        unfocusedTextColor = Cream,
                                        cursorColor = Gold
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                        }
                        if (error.isNotBlank()) {
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF3A2027)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF9E4B58))
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(error, color = Color(0xFFFFC3C7), fontSize = 13.sp)
                                    TextButton(onClick = { loadCatalog() }) { Icon(Icons.Default.Refresh, null); Text("Повторить загрузку") }
                                }
                            }
                        }
                        if (tab == "downloads") {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Сохранённые книги", color = GoldLight, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.weight(1f))
                                Text("${filtered.size}", color = Muted, fontSize = 12.sp)
                                IconButton(onClick = { loadCatalog() }) { Icon(Icons.Default.Refresh, "Обновить", tint = Gold) }
                            }
                        }
                        if (busy && books.isEmpty()) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = Gold)
                                    Spacer(Modifier.height(12.dp))
                                    Text("Загружаем библиотеку…", color = Muted)
                                }
                            }
                        } else if (filtered.isEmpty()) {
                            EmptyCatalog(
                                title = if (tab == "downloads") "Здесь пока пусто" else "Книги пока не найдены",
                                subtitle = if (tab == "downloads") "Сохраняйте бесплатные книги, чтобы читать их без интернета." else "Проверьте подключение и обновите каталог."
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (tab == "catalog") {
                                    item {
                                        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                                            Text("Истории, которые остаются с тобой", color = GoldLight, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                            Text("Открой для себя новые миры среди страниц любимых книг.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                                            Spacer(Modifier.height(18.dp))
                                            val newestBooks = books.take(10)
                                            val topPaidBooks = books.filter { !it.isFree }.sortedWith(compareByDescending<BookItem> { if (it.likes + it.dislikes > 0) it.likes.toDouble() / (it.likes + it.dislikes) else 0.0 }.thenByDescending { it.likes + it.dislikes }).take(10)
                                            val topFreeBooks = books.filter { it.isFree }.sortedWith(compareByDescending<BookItem> { if (it.likes + it.dislikes > 0) it.likes.toDouble() / (it.likes + it.dislikes) else 0.0 }.thenByDescending { it.likes + it.dislikes }).take(10)
                                            val interactiveBooks = books.filter { it.isInteractive }
                                            BookRail("Новинки", newestBooks) { book -> readingData = BookReadResult(); selected = book }
                                            BookRail("Топ книг", topBooks) { book -> readingData = BookReadResult(); selected = book }
                                            AuthorRail("Топ авторов", topAuthors, authorProfiles) { author -> selectedAuthor = author }
                                            AuthorRail("Все авторы", authorProfiles.map { profile -> profile.authorName to books.count { it.author.trim() == profile.authorName } }, authorProfiles) { author -> selectedAuthor = author }
                                            BookRail("Топ платных книг", topPaidBooks) { book -> readingData = BookReadResult(); selected = book }
                                            BookRail("Топ бесплатных книг", topFreeBooks) { book -> readingData = BookReadResult(); selected = book }
                                            if (interactiveBooks.isNotEmpty()) BookRail("Интерактивные книги", interactiveBooks) { book -> readingData = BookReadResult(); selected = book }
                                            books.filter { it.series.isNotBlank() }.groupBy { it.series }.toSortedMap().forEach { (seriesName, seriesBooks) ->
                                                BookRail("Серия: $seriesName", seriesBooks) { book -> readingData = BookReadResult(); selected = book }
                                            }
                                            books.filter { it.genre.isNotBlank() }.groupBy { it.genre }.toSortedMap().forEach { (genreName, genreBooks) ->
                                                BookRail("Жанр: $genreName", genreBooks) { book -> readingData = BookReadResult(); selected = book }
                                            }
                                            books.filter { it.author.isNotBlank() }.groupBy { it.author }.toSortedMap().forEach { (authorName, authorBooks) ->
                                                BookRail("Автор: $authorName", authorBooks) { book -> readingData = BookReadResult(); selected = book }
                                            }
                                            books.filter { it.age.isNotBlank() }.groupBy { it.age }.toSortedMap().forEach { (ageName, ageBooks) ->
                                                BookRail("Возраст: $ageName", ageBooks) { book -> readingData = BookReadResult(); selected = book }
                                            }
                                            collections.forEach { collection ->
                                                val collectionBooks = books.filter { collection.bookIds.contains(it.id) }
                                                CollectionBookRail(collection, collectionBooks) { book -> readingData = BookReadResult(); selected = book }
                                            }
                                            Spacer(Modifier.height(15.dp))
                                            Text("Категории и фильтры", color = GoldLight, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(top = 7.dp)) {
                                                Box {
                                                    OutlinedButton(onClick = { genreMenuExpanded = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Text(selectedGenre, fontSize = 10.sp) }
                                                    DropdownMenu(expanded = genreMenuExpanded, onDismissRequest = { genreMenuExpanded = false }) { genres.forEach { value -> DropdownMenuItem(text = { Text(value) }, onClick = { selectedGenre = value; genreMenuExpanded = false }) } }
                                                }
                                                Box {
                                                    OutlinedButton(onClick = { ageMenuExpanded = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Text(selectedAge, fontSize = 10.sp) }
                                                    DropdownMenu(expanded = ageMenuExpanded, onDismissRequest = { ageMenuExpanded = false }) { ages.forEach { value -> DropdownMenuItem(text = { Text(value) }, onClick = { selectedAge = value; ageMenuExpanded = false }) } }
                                                }
                                                Box {
                                                    OutlinedButton(onClick = { sortMenuExpanded = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Text(sortMode, fontSize = 10.sp) }
                                                    DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) { listOf("Рейтинг", "Название", "Сначала бесплатные").forEach { value -> DropdownMenuItem(text = { Text(value) }, onClick = { sortMode = value; sortMenuExpanded = false }) } }
                                                }
                                            }
                                            Text("${filtered.size} книг", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                                        }
                                    }
                                }
                                items(filtered, key = { it.id }) { book ->
                                    BookCard(
                                        book = book,
                                        downloaded = downloaded.contains(book.id),
                                        onOpen = { readingData = BookReadResult(); selected = book },
                                        onDelete = {
                                            if (api.deleteDownloadedBook(book.id)) {
                                                downloaded = api.downloadedIds()
                                                storageBytes = api.downloadedSizeBytes()
                                            }
                                        },
                                        onDownload = {
                                            scope.launch {
                                                try {
                                                    api.downloadBook(book.id, book.isFree)
                                                    downloaded = api.downloadedIds()
                                                    storageBytes = api.downloadedSizeBytes()
                                                } catch (e: Exception) {
                                                    error = e.message ?: "Не удалось сохранить книгу"
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthScreen(
    email: String,
    onEmail: (String) -> Unit,
    password: String,
    onPassword: (String) -> Unit,
    register: Boolean,
    onToggleMode: () -> Unit,
    busy: Boolean,
    error: String,
    onSubmit: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(PanelLight, Ink, Panel))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).clip(RoundedCornerShape(26.dp))
                .background(Panel).border(1.dp, Gold.copy(alpha = .48f), RoundedCornerShape(26.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(68.dp).clip(RoundedCornerShape(20.dp)).background(Gold.copy(alpha = .14f))
                    .border(1.dp, Gold.copy(alpha = .5f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.MenuBook, null, tint = GoldLight, modifier = Modifier.size(36.dp)) }
            Spacer(Modifier.height(15.dp))
            Text("BookCheef", color = GoldLight, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Книжная галерея", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(25.dp))
            Text(if (register) "Создать аккаунт" else "С возвращением!", color = Cream, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
            Text(if (register) "Зарегистрируйтесь, чтобы открыть свою библиотеку" else "Войдите, чтобы продолжить чтение", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = email, onValueChange = onEmail, modifier = Modifier.fillMaxWidth(),
                label = { Text("Электронная почта") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                colors = authFieldColors(), shape = RoundedCornerShape(13.dp)
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password, onValueChange = onPassword, modifier = Modifier.fillMaxWidth(),
                label = { Text("Пароль") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = authFieldColors(), shape = RoundedCornerShape(13.dp)
            )
            if (error.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(error, color = Color(0xFFFFA8AE), fontSize = 12.sp)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onSubmit,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                enabled = !busy && email.isNotBlank() && password.length >= 6,
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink, disabledContainerColor = Gold.copy(alpha = .35f))
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Ink, strokeWidth = 2.dp)
                else Text(if (register) "ЗАРЕГИСТРИРОВАТЬСЯ" else "ВОЙТИ", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onToggleMode) {
                Text(if (register) "Уже есть аккаунт? Войти" else "Нет аккаунта? Зарегистрироваться", color = GoldLight, fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, null, tint = Muted, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text("Один аккаунт для сайта и приложения", color = Muted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun authFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Gold,
    unfocusedBorderColor = Gold.copy(alpha = .32f),
    focusedLabelColor = GoldLight,
    unfocusedLabelColor = Muted,
    focusedTextColor = Cream,
    unfocusedTextColor = Cream,
    cursorColor = Gold
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookCheefHeader(title: String, onLogout: () -> Unit) {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(Gold.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MenuBook, null, tint = GoldLight)
                }
                Spacer(Modifier.width(11.dp))
                Column {
                    Text("BookCheef", color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(title, color = Muted, fontSize = 10.sp)
                }
            }
        },
        actions = { IconButton(onClick = onLogout) { Icon(Icons.Default.Logout, "Выйти", tint = Muted) } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink, titleContentColor = Cream)
    )
}


@Composable
private fun AuthorRail(title: String, authors: List<Pair<String, Int>>, profiles: List<AuthorProfile>, onSelect: (AuthorProfile) -> Unit) {
    if (authors.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(title, color = GoldLight, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        androidx.compose.foundation.lazy.LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            items(authors, key = { "author-" + it.first }) { (name, count) ->
                Card(
                    modifier = Modifier.width(176.dp).clickable { profiles.firstOrNull { it.authorName == name }?.let(onSelect) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .28f))
                ) {
                    Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Plum, PanelLight))),
                            contentAlignment = Alignment.Center
                        ) {
                            val photo = profiles.firstOrNull { it.authorName == name }?.photoUrl
                            if (!photo.isNullOrBlank()) {
                                SubcomposeAsyncImage(model = photo, contentDescription = name, modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                            } else {
                                Text(name.split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.toString() }.joinToString("").uppercase(), color = GoldLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, color = Cream, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(count.toString() + " " + (if (count == 1) "книга" else if (count < 5) "книги" else "книг"), color = Muted, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthorProfileScreen(
    profile: AuthorProfile,
    books: List<BookItem>,
    onBack: () -> Unit,
    onOpenBook: (BookItem) -> Unit
) {
    Scaffold(
        containerColor = Ink,
        topBar = {
            TopAppBar(
                title = { Text(profile.authorName, color = Cream, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = GoldLight) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink, titleContentColor = Cream)
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!profile.photoUrl.isNullOrBlank()) {
                    SubcomposeAsyncImage(model = profile.photoUrl, contentDescription = profile.authorName, modifier = Modifier.size(142.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.size(142.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Plum, PanelLight))), contentAlignment = Alignment.Center) {
                        Text(profile.authorName.split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.toString() }.joinToString("").uppercase(), color = GoldLight, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(profile.authorName, color = Cream, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                if (profile.audience.isNotBlank()) Text(profile.audience, color = Muted, fontSize = 12.sp)
            }
            if (profile.bio.isNotBlank()) AuthorInfoBlock("ОБ АВТОРЕ", profile.bio)
            if (profile.style.isNotBlank()) AuthorInfoBlock("ХАРАКТЕР ПРОИЗВЕДЕНИЙ", profile.style)
            if (profile.genres.isNotEmpty()) AuthorInfoBlock("ЖАНРЫ", profile.genres.joinToString(" · "))
            if (profile.themes.isNotEmpty()) AuthorInfoBlock("ТЕМЫ И МОТИВЫ", profile.themes.joinToString(" · "))
            Text("КНИГИ АВТОРА · ${books.size}", color = GoldLight, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (books.isEmpty()) {
                Text("Пока нет опубликованных книг.", color = Muted, fontSize = 13.sp)
            } else {
                books.forEach { book ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenBook(book) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .22f))
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!book.coverUrl.isNullOrBlank()) {
                                SubcomposeAsyncImage(model = book.coverUrl, contentDescription = book.title, modifier = Modifier.size(width = 64.dp, height = 88.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(book.title, color = Cream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                if (book.genre.isNotBlank()) Text(book.genre, color = Muted, fontSize = 11.sp)
                                Text(book.description, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthorInfoBlock(title: String, body: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(body, color = Cream, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun BookRail(title: String, books: List<BookItem>, onOpen: (BookItem) -> Unit) {
    if (books.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(title, color = GoldLight, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        androidx.compose.foundation.lazy.LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            items(books, key = { "rail-$title-${it.id}" }) { book ->
                Card(
                    modifier = Modifier.width(116.dp).clickable { onOpen(book) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .24f))
                ) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(148.dp).background(Brush.linearGradient(listOf(Plum, PanelLight)))) {
                            SubcomposeAsyncImage(
                                model = book.coverUrl,
                                contentDescription = "Обложка: ${book.title}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                loading = { CoverPlaceholder(book.title) },
                                error = { CoverPlaceholder(book.title) }
                            )
                            Text(
                                if (book.isFree) "БЕСПЛАТНО" else "PRO",
                                color = Cream,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Plum.copy(alpha = .92f)).padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                        Column(Modifier.padding(8.dp)) {
                            Text(book.title, color = Cream, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
                            if (book.likes + book.dislikes > 0) Text("👍 ${book.likes}  👎 ${book.dislikes}", color = Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionBookRail(collection: BookCollection, books: List<BookItem>, onOpen: (BookItem) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 54.dp, height = 68.dp).clip(RoundedCornerShape(8.dp)).background(PanelLight)) {
                SubcomposeAsyncImage(
                    model = collection.coverUrl,
                    contentDescription = "Обложка подборки: ${collection.name}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    loading = { CoverPlaceholder(collection.name) },
                    error = { CoverPlaceholder(collection.name) }
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(collection.name, color = GoldLight, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (collection.description.isNotBlank()) Text(collection.description, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${books.size} книг", color = Muted, fontSize = 10.sp)
            }
        }
        if (books.isNotEmpty()) {
            androidx.compose.foundation.lazy.LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(books, key = { "collection-${collection.id}-${it.id}" }) { book ->
                    CollectionBookTile(book, onOpen)
                }
            }
        }
    }
}

@Composable
private fun CollectionBookTile(book: BookItem, onOpen: (BookItem) -> Unit) {
    Card(
        modifier = Modifier.width(116.dp).clickable { onOpen(book) },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .24f))
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(148.dp).background(Brush.linearGradient(listOf(Plum, PanelLight)))) {
                SubcomposeAsyncImage(
                    model = book.coverUrl,
                    contentDescription = "Обложка: ${book.title}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    loading = { CoverPlaceholder(book.title) },
                    error = { CoverPlaceholder(book.title) }
                )
            }
            Text(book.title, color = Cream, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
        }
    }
}

@Composable
private fun BookCard(book: BookItem, downloaded: Boolean, onOpen: () -> Unit, onDownload: () -> Unit, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .27f))
    ) {
        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(106.dp).height(148.dp).clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Plum, PanelLight)))
            ) {
                SubcomposeAsyncImage(
                    model = book.coverUrl,
                    contentDescription = "Обложка: ${book.title}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    loading = { CoverPlaceholder(book.title) },
                    error = { CoverPlaceholder(book.title) }
                )
                if (book.id in EditorialPublicDomainCoverIds) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xDD101721), Color.Transparent, Color(0xBB101721))))) {
                        Column(Modifier.align(Alignment.TopStart).padding(horizontal = 8.dp, vertical = 9.dp)) {
                            Text(book.author.uppercase(), color = Color(0xFFF0C779), fontSize = 6.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(book.title, color = Color(0xFFFFF0D2), fontSize = 12.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                        if (book.age.isNotBlank()) {
                            Text(book.age, color = Color(0xFFFFF0D2), fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(7.dp).clip(CircleShape).background(Color(0xCC101721)).padding(horizontal = 7.dp, vertical = 4.dp))
                        }
                    }
                }
                if (book.isInteractive) {
                    Box(Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Plum).padding(horizontal = 6.dp, vertical = 3.dp)) {
                        Text("ИНТЕРАКТИВ", color = Cream, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, color = Cream, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (book.author.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(book.author, color = GoldLight, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                if (book.description.isNotBlank()) Text(book.description, color = Muted, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val metadata = listOf(book.age, book.genre, book.series).filter { it.isNotBlank() }.joinToString(" · ")
                if (metadata.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(metadata, color = Muted.copy(alpha = .8f), fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(CircleShape).background(if (book.isFree) Color(0xFF254436) else Color(0xFF49371F)).padding(horizontal = 9.dp, vertical = 4.dp)) {
                        Text(if (book.isFree) "БЕСПЛАТНО" else "PRO", color = if (book.isFree) Color(0xFFA9E2BF) else GoldLight, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.weight(1f))
                    if (book.isFree) {
                        if (downloaded) {
                            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Delete, "Удалить скачанную книгу", tint = GoldLight, modifier = Modifier.size(19.dp))
                            }
                        } else {
                            IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Download, "Скачать", tint = Muted, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverPlaceholder(title: String) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Plum, PanelLight))).padding(8.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Default.MenuBook, null, tint = Gold, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, color = Cream, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReaderScreen(
    book: BookItem,
    data: BookReadResult,
    loading: Boolean,
    scrollState: androidx.compose.foundation.ScrollState,
    textScale: Float,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeFootnote by remember(book.id) { mutableStateOf(-1) }
    var activeNode by remember(book.id, data.interactiveContent) { mutableStateOf(data.interactiveContent?.optString("start").orEmpty()) }
    val nodes = data.interactiveContent?.optJSONArray("nodes")
    val scene = (0 until (nodes?.length() ?: 0)).mapNotNull { nodes?.optJSONObject(it) }.firstOrNull { it.optString("id") == activeNode }
    val footnotes = (0 until data.footnotes.length()).mapNotNull { data.footnotes.optJSONObject(it) }
    val questions = (0 until data.readerQuestions.length()).mapNotNull { data.readerQuestions.optJSONObject(it) }
    val answers = remember(book.id) { mutableStateMapOf<Int, Boolean>() }
    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = GoldLight) }
            Text(book.title, color = Cream, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
        }
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = Gold); Spacer(Modifier.height(12.dp)); Text("Открываем книгу…", color = Muted) } }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 20.dp, vertical = 20.dp)) {
                Text(book.title, color = GoldLight, fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp)
                if (book.author.isNotBlank()) Text(book.author, color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(20.dp))
                if (scene != null) {
                    Text("ВАШ ВЫБОР · " + scene.optString("title", scene.optString("id")), color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    ReaderIllustration(scene.optString("image_start"), scene.optString("image_start_alt"))
                    ReaderTextBlocks(scene.optString("text"), footnotes, textScale, onFootnote = { activeFootnote = it })
                    ReaderIllustration(scene.optString("image_end"), scene.optString("image_end_alt"))
                    val choices = scene.optJSONArray("choices") ?: org.json.JSONArray()
                    if (choices.length() > 0) {
                        Spacer(Modifier.height(18.dp)); Text("Что будете делать?", color = GoldLight, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        for (i in 0 until choices.length()) {
                            val choice = choices.optJSONObject(i) ?: continue
                            val target = choice.optString("target")
                            val buttonColor = runCatching { Color(android.graphics.Color.parseColor(choice.optString("buttonColor", "#563b78"))) }.getOrDefault(Plum)
                            val textColor = runCatching { Color(android.graphics.Color.parseColor(choice.optString("textColor", "#ffffff"))) }.getOrDefault(Cream)
                            Button(onClick = { if ((0 until (nodes?.length() ?: 0)).any { nodes?.optJSONObject(it)?.optString("id") == target }) { activeNode = target; scope.launch { scrollState.animateScrollTo(0) } } }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = ButtonDefaults.buttonColors(containerColor = buttonColor, contentColor = textColor), shape = RoundedCornerShape(12.dp)) { Text(choice.optString("label", "Выбрать")) }
                        }
                    } else {
                        Text("Конец этой истории", color = GoldLight, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp))
                        OutlinedButton(onClick = { activeNode = data.interactiveContent?.optString("start").orEmpty(); scope.launch { scrollState.animateScrollTo(0) } }) { Text("Начать заново") }
                    }
                } else {
                    ReaderTextBlocks(data.text.ifBlank { "В этой книге пока нет текста." }, footnotes, textScale, onFootnote = { activeFootnote = it })
                }
                if (activeFootnote in footnotes.indices) {
                    val note = footnotes[activeFootnote]
                    Card(Modifier.fillMaxWidth().padding(top = 14.dp), colors = CardDefaults.cardColors(containerColor = PanelLight), border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .5f))) {
                        Column(Modifier.padding(14.dp)) {
                            Text("СНОСКА " + (activeFootnote + 1) + " · " + note.optString("word", note.optString("term")), color = GoldLight, fontWeight = FontWeight.Bold)
                            Text(note.optString("text", note.optString("note")), color = Cream, modifier = Modifier.padding(top = 6.dp), fontSize = (14f * textScale).sp, lineHeight = (22f * textScale).sp)
                            TextButton(onClick = { activeFootnote = -1 }) { Text("Закрыть", color = GoldLight) }
                        }
                    }
                }
                if (footnotes.isNotEmpty()) {
                    Spacer(Modifier.height(26.dp)); Text(data.footnoteStyle.optString("title", "Сноски"), color = GoldLight, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    footnotes.forEachIndexed { index, note ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp).clip(RoundedCornerShape(10.dp)).background(Panel).clickable { activeFootnote = index }.padding(12.dp)) {
                            Text((index + 1).toString() + ". " + note.optString("word", note.optString("term")), color = Gold, fontWeight = FontWeight.SemiBold)
                            Text(note.optString("text", note.optString("note")), color = Cream, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                    }
                }
                if (questions.isNotEmpty()) {
                    Spacer(Modifier.height(26.dp)); Text("ПРОВЕРЬ СЕБЯ", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold); Text("Вопросы к читателю", color = GoldLight, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    questions.forEachIndexed { index, q ->
                        Card(Modifier.fillMaxWidth().padding(top = 10.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                            Column(Modifier.padding(14.dp)) {
                                Text((index + 1).toString() + ". " + q.optString("question"), color = Cream, fontWeight = FontWeight.SemiBold)
                                TextButton(onClick = { answers[index] = !(answers[index] ?: false) }) { Text(if (answers[index] == true) "Скрыть ответ" else "Показать ответ", color = GoldLight) }
                                if (answers[index] == true) Text(q.optString("answer"), color = Muted, fontSize = 14.sp, lineHeight = 21.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(60.dp))
            }
        }
    }
}

@Composable
private fun ReaderTextBlocks(content: String, footnotes: List<JSONObject>, textScale: Float, onFootnote: (Int) -> Unit) {
    val imageRegex = Regex("^!\\[([^\\]]*)]\\((https?://[^\\s)]+)\\)$")
    content.split(Regex("\\n\\s*\\n")).forEach { raw ->
        val block = raw.trim()
        if (block.isBlank()) return@forEach
        val image = imageRegex.matchEntire(block)
        if (image != null) ReaderIllustration(image.groupValues[2], image.groupValues[1])
        else {
            val heading = Regex("^(#{1,3})\\s+(.+)$").matchEntire(block)
            if (heading != null) Text(heading.groupValues[2], color = GoldLight, fontSize = (if (heading.groupValues[1].length == 1) 23f else 19f).sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            else {
                val annotated = buildAnnotatedString {
                    var position = 0
                    val terms = footnotes.mapIndexedNotNull { index, note -> val term = note.optString("word", note.optString("term")).trim(); if (term.isNotBlank()) index to term else null }.sortedByDescending { it.second.length }
                    while (position < block.length) {
                        val match = terms.mapNotNull { pair -> Regex("(?i)(?<![\\p{L}\\p{N}_])" + Regex.escape(pair.second) + "(?![\\p{L}\\p{N}_])").find(block, position)?.let { Triple(it.range.first, it.range.last + 1, pair.first) } }.minByOrNull { it.first }
                        if (match == null) { append(block.substring(position)); break }
                        if (match.first > position) append(block.substring(position, match.first))
                        pushStringAnnotation("footnote", match.third.toString())
                        withStyle(SpanStyle(color = GoldLight, textDecoration = TextDecoration.Underline)) { append(block.substring(match.first, match.second)) }
                        pop(); position = match.second
                    }
                }
                ClickableText(text = annotated, style = MaterialTheme.typography.bodyLarge.copy(color = Cream, fontSize = (17f * textScale).sp, lineHeight = (28f * textScale).sp), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), onClick = { offset -> annotated.getStringAnnotations("footnote", offset, offset).firstOrNull()?.item?.toIntOrNull()?.let(onFootnote) })
            }
        }
    }
}

@Composable
private fun ReaderIllustration(url: String?, alt: String?) {
    val imageUrl = url?.trim().orEmpty()
    if (imageUrl.startsWith("https://") || imageUrl.startsWith("http://")) {
        SubcomposeAsyncImage(model = imageUrl, contentDescription = alt?.ifBlank { null } ?: "Иллюстрация книги", modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(14.dp)).heightIn(min = 120.dp, max = 420.dp), contentScale = ContentScale.Fit, loading = { Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Gold) } }, error = { Box(Modifier.fillMaxWidth().height(90.dp).background(Panel), contentAlignment = Alignment.Center) { Text("Не удалось загрузить иллюстрацию", color = Muted) } })
    }
}

@Composable
private fun AccountScreen(
    api: BookCheefApi,
    onMergeComplete: () -> Unit,
    email: String,
    textScale: Float,
    onTextScale: (Float) -> Unit,
    onReset: () -> Unit,
    themeMode: String,
    onThemeMode: (String) -> Unit,
    downloadedCount: Int,
    storageBytes: Long,
    onLogout: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var mergeEmail by remember { mutableStateOf("") }
    var mergePassword by remember { mutableStateOf("") }
    var mergeSecondarySession by remember { mutableStateOf<JSONObject?>(null) }
    var mergePreview by remember { mutableStateOf<JSONObject?>(null) }
    var mergeBusy by remember { mutableStateOf(false) }
    var mergeError by remember { mutableStateOf("") }
    var mergeNotice by remember { mutableStateOf("") }
    var confirmMerge by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = Panel), border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .3f))) {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Gold.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Person, null, tint = GoldLight, modifier = Modifier.size(27.dp))
                }
                Spacer(Modifier.width(13.dp))
                Column {
                    Text("Ваш аккаунт BookCheef", color = GoldLight, fontWeight = FontWeight.SemiBold)
                    Text(email.ifBlank { "Аккаунт BookCheef" }, color = Muted, fontSize = 12.sp)
                }
            }
        }
        Text("Привязка и слияние аккаунтов", color = GoldLight, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .24f))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Объедини два профиля BookCheef", color = Cream, fontWeight = FontWeight.SemiBold)
                Text("Подтверди владение вторым аккаунтом. Система сравнит репутацию и выберет профиль с более высоким результатом. Избранное, отзывы, оценки, прогресс чтения, подписка и заявки автора будут объединены.", color = Muted, fontSize = 12.sp)
                if (mergeSecondarySession == null) {
                    OutlinedTextField(value = mergeEmail, onValueChange = { mergeEmail = it }, label = { Text("Email второго аккаунта") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    OutlinedTextField(value = mergePassword, onValueChange = { mergePassword = it }, label = { Text("Пароль второго аккаунта") }, singleLine = true, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation())
                    Button(
                        onClick = {
                            scope.launch {
                                mergeBusy = true; mergeError = ""; mergeNotice = ""
                                try {
                                    mergeSecondarySession = api.authenticateSecondary(mergeEmail.trim(), mergePassword)
                                    mergePreview = null
                                    mergeNotice = "Второй аккаунт подтверждён."
                                } catch (e: Exception) { mergeError = e.message ?: "Не удалось подтвердить второй аккаунт." }
                                mergeBusy = false
                            }
                        },
                        enabled = !mergeBusy && mergeEmail.contains("@") && mergePassword.length >= 6,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                    ) { Text(if (mergeBusy) "Проверяем…" else "Подтвердить второй аккаунт") }
                    Text("В Android сейчас доступно подтверждение второго профиля по email и паролю. Для OAuth-входа (Google, Telegram, VK, Apple, Госуслуги) используй мастер слияния на сайте BookCheef.", color = Muted, fontSize = 11.sp)
                    TextButton(onClick = { uriHandler.openUri("https://xn--80ajilqnfgu.space/BookCheef/account") }) { Text("Привязать Google, Telegram и другие способы на сайте", color = GoldLight) }
                } else {
                    val secondaryUser = mergeSecondarySession?.optJSONObject("user")
                    Text("Второй аккаунт подтверждён: " + (secondaryUser?.optString("email") ?: mergeEmail), color = GoldLight, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    mergeBusy = true; mergeError = ""; mergeNotice = ""
                                    try { mergePreview = api.previewAccountMerge(mergeSecondarySession!!) }
                                    catch (e: Exception) { mergeError = e.message ?: "Не удалось сравнить аккаунты." }
                                    mergeBusy = false
                                }
                            },
                            enabled = !mergeBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink),
                            modifier = Modifier.weight(1f)
                        ) { Text(if (mergeBusy) "Сравниваем…" else "Сравнить репутацию") }
                        OutlinedButton(onClick = { mergeSecondarySession = null; mergePreview = null; mergePassword = ""; mergeNotice = ""; mergeError = "" }, enabled = !mergeBusy) { Text("Отказаться", color = GoldLight) }
                    }
                }
                mergePreview?.let { preview ->
                    val accounts = preview.optJSONArray("accounts")
                    val winnerId = preview.optString("winnerId")
                    Text("Сравнение репутации", color = Cream, fontWeight = FontWeight.SemiBold)
                    if (accounts != null) {
                        for (i in 0 until accounts.length()) {
                            val account = accounts.optJSONObject(i) ?: continue
                            val components = account.optJSONObject("components") ?: JSONObject()
                            val stats = account.optJSONObject("stats") ?: JSONObject()
                            val isWinner = account.optString("id") == winnerId
                            Card(colors = CardDefaults.cardColors(containerColor = if (isWinner) Gold.copy(alpha = .12f) else PanelLight), border = androidx.compose.foundation.BorderStroke(1.dp, if (isWinner) Gold.copy(alpha = .6f) else Muted.copy(alpha = .2f))) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(account.optString("displayName"), color = Cream, fontWeight = FontWeight.SemiBold)
                                    if (isWinner) Text("Основной профиль", color = GoldLight, fontSize = 11.sp)
                                    Text(String.format(java.util.Locale.US, "%.2f / 100", account.optDouble("score")), color = GoldLight, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                    Text("Отзывы: " + components.optDouble("reviews") + " · Активность: " + components.optDouble("activity") + " · Вклад: " + components.optDouble("contributions") + " · Достижения: " + components.optDouble("achievements"), color = Muted, fontSize = 10.sp)
                                    Text(stats.optInt("reviews").toString() + " отзывов · " + stats.optInt("activeDays") + " дней активности · " + stats.optInt("completedBooks") + " книг прочитано", color = Muted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    Text("Основным станет профиль с большей репутацией. Его имя и аватар сохранятся. Файлы книг и аудио не копируются: их ссылки останутся без изменений.", color = Muted, fontSize = 11.sp)
                    if (preview.optBoolean("emailPasswordWillBeRemoved")) {
                        Text("Важно: email и пароль удаляемого аккаунта не переносятся. После слияния используй логин и пароль основного профиля.", color = Color(0xFFE7B46E), fontSize = 11.sp)
                    }
                    Button(onClick = { confirmMerge = true }, enabled = !mergeBusy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) {
                        Text(if (mergeBusy) "Объединяем…" else "Выполнить слияние")
                    }
                }
                if (mergeError.isNotBlank()) Text(mergeError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                if (mergeNotice.isNotBlank()) Text(mergeNotice, color = GoldLight, fontSize = 12.sp)
            }
        }
        if (confirmMerge && mergePreview != null && mergeSecondarySession != null) {
            AlertDialog(
                onDismissRequest = { confirmMerge = false },
                title = { Text("Подтвердить слияние?") },
                text = { Text("Дублирующий аккаунт будет удалён без возможности восстановления. Все пользовательские данные будут объединены с основным профилем. Продолжить?") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmMerge = false
                        scope.launch {
                            mergeBusy = true; mergeError = ""; mergeNotice = ""
                            try {
                                val result = api.mergeAccounts(mergeSecondarySession!!, mergePreview!!.optString("winnerId"))
                                if (!result.optBoolean("success")) throw IllegalStateException(result.optString("error", "Слияние не завершено."))
                                mergeSecondarySession = null; mergePreview = null; mergePassword = ""
                                mergeNotice = "Аккаунты объединены. Основной профиль сохранён, дублирующий аккаунт удалён."
                                onMergeComplete()
                            } catch (e: Exception) { mergeError = e.message ?: "Не удалось выполнить слияние." }
                            mergeBusy = false
                        }
                    }) { Text("Объединить", color = GoldLight) }
                },
                dismissButton = { TextButton(onClick = { confirmMerge = false }) { Text("Отмена", color = Muted) } }
            )
        }
        Text("Настройки чтения", color = GoldLight, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(16.dp)) {
                Text("Размер текста", color = Cream, fontWeight = FontWeight.Medium)
                Text("${(textScale * 100).toInt()}%", color = GoldLight, fontSize = 13.sp)
                Text("Пример того, как будет выглядеть текст книги:", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                Text("В маленьком лесу жил любознательный совёнок. Каждый вечер он открывал новую страницу и узнавал что-то интересное.", color = Cream, fontSize = (16f * textScale).sp, lineHeight = (24f * textScale).sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(PanelLight).padding(12.dp))
                Slider(value = textScale, onValueChange = onTextScale, valueRange = .85f..1.8f, colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Меньше", color = Muted, fontSize = 11.sp)
                    Text("Больше", color = Muted, fontSize = 11.sp)
                }
                TextButton(onClick = onReset) { Text("Сбросить размер", color = GoldLight) }
            }
        }
        Text("Оформление", color = GoldLight, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Тема приложения", color = Cream, fontWeight = FontWeight.Medium)
                listOf("system" to "Как на телефоне", "light" to "Светлая", "dark" to "Тёмная").forEach { (value, label) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).clickable { onThemeMode(value) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = themeMode == value, onClick = { onThemeMode(value) }, colors = RadioButtonDefaults.colors(selectedColor = Gold))
                        Text(label, color = Cream, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        Text("Офлайн-библиотека", color = GoldLight, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(16.dp)) {
                Text("Скачано книг: $downloadedCount", color = Cream, fontWeight = FontWeight.Medium)
                Text("Занято: " + android.text.format.Formatter.formatShortFileSize(androidx.compose.ui.platform.LocalContext.current, storageBytes), color = Muted, fontSize = 12.sp)
                Text("Удалять книги можно во вкладке «Офлайн» — нажмите на значок корзины.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
            }
        }
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldLight), border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = .5f))) {
            Icon(Icons.Default.Logout, null)
            Spacer(Modifier.width(8.dp))
            Text("Выйти из аккаунта")
        }
    }
}

@Composable
private fun EmptyCatalog(title: String, subtitle: String) {
    Box(Modifier.fillMaxSize().padding(30.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.MenuBook, null, tint = Gold.copy(alpha = .75f), modifier = Modifier.size(52.dp))
            Spacer(Modifier.height(12.dp))
            Text(title, color = Cream, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(7.dp))
            Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

private suspend fun withFrameNanosCompat() {
    kotlinx.coroutines.yield()
}
