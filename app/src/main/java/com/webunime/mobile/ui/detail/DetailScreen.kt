package com.webunime.mobile.ui.detail

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.webunime.mobile.WebunimeApp
import com.webunime.mobile.data.AnimeDetail
import com.webunime.mobile.data.EpisodeSummary
import com.webunime.mobile.data.SeasonGroup
import com.webunime.mobile.ui.account.AuthDialog
import com.webunime.mobile.ui.components.qualityLabel
import com.webunime.mobile.ui.components.MetaChip
import com.webunime.mobile.ui.components.SectionTitle
import com.webunime.mobile.ui.components.SimpleDropdown
import com.webunime.mobile.ui.player.PlayerActivity
import com.webunime.mobile.ui.theme.Appear
import com.webunime.mobile.ui.theme.WuAccent
import com.webunime.mobile.ui.theme.WuBg
import com.webunime.mobile.ui.theme.WuStroke
import com.webunime.mobile.ui.theme.WuSurface
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    slug: String,
    collection: String = "anime",
    initialEpisode: Int = -1,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as WebunimeApp
    val scope = rememberCoroutineScope()

    var detail by remember { mutableStateOf<AnimeDetail?>(null) }
    var seasons by remember { mutableStateOf<List<SeasonGroup>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var selectedBySeason by remember { mutableStateOf<Map<String, EpisodeSummary>>(emptyMap()) }

    // Favorit akun WEBUNIME (sinkron dengan web) memakai koleksi asli di server.
    var serverCollection by remember { mutableStateOf<String?>(null) }
    val favorites by app.favorites.items.collectAsState()
    val isFavorite = serverCollection?.let { col ->
        favorites.any { it.collection == col && it.slug == slug.lowercase() }
    } ?: false
    var favBusy by remember { mutableStateOf(false) }
    var askLogin by remember { mutableStateOf(false) }
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* ditolak: favorit tetap tersimpan, notifikasi tetap ada di kotak notifikasi akun */ }

    fun toggleFavorite() {
        val col = serverCollection ?: return
        if (app.webAuth.user.value == null) {
            askLogin = true
            return
        }
        if (favBusy) return
        favBusy = true
        scope.launch {
            runCatching {
                if (isFavorite) {
                    app.favorites.remove(col, slug)
                } else {
                    val d = detail
                    app.favorites.add(col, slug, d?.displayTitle(), d?.thumbnail)
                    app.episodeAlerts.remember(col, slug, d?.episodes?.mapNotNull { it.episode }?.maxOrNull())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }.onSuccess {
                Toast.makeText(
                    context,
                    if (isFavorite) "Dihapus dari favorit" else "Ditambahkan ke favorit",
                    Toast.LENGTH_SHORT,
                ).show()
            }.onFailure {
                Toast.makeText(context, it.message ?: "Gagal memperbarui favorit", Toast.LENGTH_SHORT).show()
            }
            favBusy = false
        }
    }

    LaunchedEffect(slug, collection) {
        serverCollection = runCatching { app.catalogApi.serverCollection(slug, collection) }.getOrNull()
    }

    if (askLogin) {
        AuthDialog(
            onDismiss = { askLogin = false },
            onSignedIn = { toggleFavorite() },
            lead = "Masuk untuk menyimpan favorit dan dapat notifikasi episode baru.",
        )
    }

    fun reload() {
        scope.launch {
            loading = true
            error = null
            runCatching {
                val d = app.catalogApi.anime(slug, collection)
                val s = app.catalogApi.seasonsFor(slug, collection)
                d to s
            }.onSuccess { (d, s) ->
                detail = d
                seasons = s
                selectedBySeason = s.associate { group ->
                    val pick = group.episodes.firstOrNull { it.episode == initialEpisode }
                        ?: group.episodes.lastOrNull()
                        ?: group.episodes.firstOrNull()
                    group.animeSlug to (pick ?: EpisodeSummary())
                }.filterValues { it.episode != null }
            }.onFailure { error = it.message }
            loading = false
        }
    }

    fun openPlayer(animeSlug: String, episode: Int, title: String) {
        val i = Intent(context, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_SLUG, animeSlug)
            putExtra(PlayerActivity.EXTRA_EPISODE, episode)
            putExtra(PlayerActivity.EXTRA_TITLE, title)
            putExtra(PlayerActivity.EXTRA_COLLECTION, collection)
        }
        context.startActivity(i)
        scope.launch {
            runCatching { app.userRepository.grantEpisodeXp() }
        }
    }

    LaunchedEffect(slug, collection, initialEpisode) { reload() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        detail?.displayTitle() ?: "Detail",
                        maxLines = 1,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { toggleFavorite() },
                        enabled = serverCollection != null && !favBusy,
                    ) {
                        Icon(
                            if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isFavorite) "Hapus dari favorit" else "Tambah ke favorit",
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = WuSurface.copy(alpha = 0.92f),
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.verticalGradient(listOf(WuSurface.copy(alpha = 0.55f), WuBg, WuBg)),
                ),
        ) {
            AnimatedContent(
                targetState = when {
                    loading && detail == null -> "loading"
                    error != null && detail == null -> "error"
                    else -> "content"
                },
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "detailState",
            ) { state ->
                when (state) {
                    "loading" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    "error" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { reload() }) { Text("Coba lagi") }
                        }
                    }
                    else -> {
                        val data = detail ?: return@AnimatedContent
                        val shape = MaterialTheme.shapes.medium
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Appear {
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Box(
                                        Modifier
                                            .weight(0.38f)
                                            .aspectRatio(2f / 3f)
                                            .clip(shape)
                                            .border(1.dp, WuStroke.copy(alpha = 0.55f), shape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        AsyncImage(
                                            model = data.thumbnail,
                                            contentDescription = data.displayTitle(),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(40.dp)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = 0.45f),
                                                        ),
                                                    ),
                                                ),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(0.62f)) {
                                        Text(
                                            data.displayTitle(),
                                            style = MaterialTheme.typography.titleLarge,
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            data.rating?.takeIf { it.isNotBlank() }?.let {
                                                MetaChip("\u2605 $it", accent = true)
                                            }
                                            data.type?.takeIf { it.isNotBlank() }?.let {
                                                MetaChip(it)
                                            }
                                            val isMovie = collection == "movies" || collection == "horror"
                                            if (!isMovie) {
                                                data.episodes_count?.let {
                                                    MetaChip("$it episode")
                                                }
                                            }
                                        }
                                        data.genre?.takeIf { it.isNotEmpty() }?.let { genres ->
                                            Text(
                                                genres.joinToString(" · "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(top = 10.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            data.sinopsis?.takeIf { it.isNotBlank() }?.let { syn ->
                                Appear(delayMs = 80) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionTitle(
                                            "Sinopsis",
                                            modifier = Modifier.padding(horizontal = 0.dp),
                                        )
                                        Text(
                                            syn,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Appear(delayMs = 140) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    HorizontalDivider(color = WuStroke.copy(alpha = 0.6f))
                                    SectionTitle(
                                        "Tonton",
                                        modifier = Modifier.padding(horizontal = 0.dp),
                                    )
                                    val isMovie = collection == "movies" || collection == "horror"
                                    Text(
                                        if (isMovie) "Tekan untuk mulai menonton" else "Pilih episode untuk mulai menonton",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (isMovie && data.episodes.isNotEmpty()) {
                                        Box(Modifier.fillMaxWidth()) {
                                            Button(
                                                onClick = {
                                                    openPlayer(
                                                        slug,
                                                        data.episodes.first().episode ?: 1,
                                                        data.displayTitle(),
                                                    )
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(52.dp),
                                                shape = MaterialTheme.shapes.medium,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = WuAccent,
                                                    contentColor = Color.White,
                                                ),
                                            ) {
                                                Icon(
                                                    Icons.Default.PlayArrow,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    "Putar film",
                                                    style = MaterialTheme.typography.titleMedium,
                                                )
                                            }
                                            qualityLabel(data.quality)?.let { quality ->
                                            Badge(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(top = 6.dp, end = 10.dp),
                                                containerColor = Color.White,
                                                contentColor = WuAccent,
                                            ) {
                                                Text(
                                                    quality,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                            }
                                        }
                                    }

                                    val groups = seasons.ifEmpty {
                                        listOf(
                                            SeasonGroup(
                                                label = "Episode",
                                                animeSlug = slug,
                                                episodes = data.episodes,
                                                isCurrent = true,
                                            ),
                                        )
                                    }

                                    if (!isMovie) groups.forEach { group ->
                                        val selected = selectedBySeason[group.animeSlug]
                                        val dropdownLabel =
                                            if (groups.size > 1) group.label else "Episode"
                                        SimpleDropdown(
                                            label = dropdownLabel,
                                            options = group.episodes,
                                            selected = selected,
                                            optionLabel = { it.displayLabel() },
                                            onSelect = { ep ->
                                                selectedBySeason =
                                                    selectedBySeason + (group.animeSlug to ep)
                                                val n = ep.episode ?: return@SimpleDropdown
                                                openPlayer(
                                                    group.animeSlug,
                                                    n,
                                                    data.displayTitle(),
                                                )
                                            },
                                        )
                                    }

                                    if (!isMovie && groups.all { it.episodes.isEmpty() }) {
                                        Text(
                                            "Belum ada episode.",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (isMovie && data.episodes.isEmpty()) {
                                        Text(
                                            "Belum ada server.",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}
