package com.armsx3.cabinet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.armsx2.GameInfo
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.ui.common.GameCoverArt

/** Which home screen the player picked (Settings > App), and how much of the hall is on show. */
object HomeLook {
    private const val KEY_HALL = "camsx3.home.hall"
    private const val KEY_CLEAN = "camsx3.home.hall.clean"

    private val hallState by lazy { mutableStateOf(read(KEY_HALL, true)) }
    private val cleanState by lazy { mutableStateOf(read(KEY_CLEAN, false)) }

    /** The arcade hall; off is the LED wall and blades of 0.0.4. */
    val hall: Boolean get() = hallState.value

    /** The hall with only the cabinet: no list, no card. */
    val clean: Boolean get() = cleanState.value

    fun setHall(on: Boolean) = write(KEY_HALL, on).also { hallState.value = on }

    fun setClean(on: Boolean) = write(KEY_CLEAN, on).also { cleanState.value = on }

    private fun read(key: String, default: Boolean) = runCatching { MainActivityRuntime.prefs.getBoolean(key, default) }.getOrDefault(default)

    private fun write(key: String, value: Boolean) {
        runCatching { MainActivityRuntime.prefs.edit { putBoolean(key, value) } }
    }
}

/** Where the hall's pictures are; the PC previews point it at a folder to try another set. */
internal var hallArt = "file:///android_asset/hall"

/** The blue of the hall's signs: the selection and the card's edge. */
private val HallBlue = Color(0xFF63C8FF)
private val Glass = Color(0xFF0A141F)

private class Facts(val genre: String, val year: String, val board: String, val controls: String)

private val FACTS = mapOf(
    "T6AR00000" to Facts("3D fighter", "2007", "System 357", "Stick, 4 buttons"),
    "T6BR00000" to Facts("3D fighter", "2008", "System 357", "Stick, 4 buttons"),
    "TTT2A0000" to Facts("3D tag fighter", "2011", "System 369", "Stick, 5 buttons"),
    "TTT2U0000" to Facts("3D tag fighter", "2012", "System 369", "Stick, 5 buttons"),
    "DBZBR0000" to Facts("Arena fighter", "2011", "System 357", "Stick, buttons"),
    "EXVSFB000" to Facts("Versus action", "2012", "System 357", "Stick, 4 buttons"),
    "TAIKOGRN0" to Facts("Rhythm", "", "System 357", "Two drums"),
    "DE4D00000" to Facts("Horror gun game", "2012", "System 357", "Light guns"),
    "DPSE00000" to Facts("Gun game", "", "System 357", "Guns, ship's wheel"),
    "SZAKB0000" to Facts("Gun game", "2014", "System 357", "Light guns"),
    "RZST00000" to Facts("Gun game", "2009", "System 357", "Guns, pedal"),
)

/**
 * The arcade hall: a rendered room with the selected game's own cabinet in front, the games in a list
 * on the left and a card with the game's facts on the right. A screen with no room for the card
 * doesn't get one; [HomeLook.clean] leaves the cabinet alone.
 */
@Composable
internal fun HallScreen(
    games: List<GameInfo>,
    index: Int,
    clean: Boolean,
    topBar: @Composable (compact: Boolean) -> Unit,
    hintBar: @Composable () -> Unit,
    empty: @Composable () -> Unit,
    onOpenGameSettings: (GameInfo) -> Unit,
) {
    val selected = games.getOrNull(index)
    val pull = remember { Animatable(0f) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF07090D))) {
        val narrow = maxWidth / maxHeight < 1.6f
        val card = !clean && !narrow && maxWidth >= 720.dp
        val listWidth = if (narrow) maxWidth * 0.33f else (maxWidth * 0.285f).coerceAtMost(300.dp)
        val cardWidth = (maxWidth * 0.275f).coerceAtMost(290.dp)
        HallPicture(selected, narrow)
        // Shade only where words sit: along the top and bottom, and behind the list.
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.90f), 0.09f to Color.Black.copy(alpha = 0.72f), 0.19f to Color.Transparent, 0.84f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f)))
                if (!clean) drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.72f), (if (narrow) 0.40f else 0.33f) to Color.Transparent))
            },
        )
        Column(Modifier.fillMaxSize()) {
            topBar(narrow)
            Row(Modifier.fillMaxWidth().weight(1f)) {
                if (!clean && games.isNotEmpty()) {
                    GameList(games, index, narrow, Modifier.width(listWidth).fillMaxHeight(), onOpenGameSettings)
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .swipeGames(index, games.size, pull, CabinetState::swipeTo)
                        .tap(onLongPress = { selected?.let(onOpenGameSettings) }) { selected?.let(CabinetState::play) },
                    contentAlignment = Alignment.BottomStart,
                ) {
                    when {
                        selected == null -> empty()
                        clean -> CleanTitle(selected, index, games.size, narrow)
                    }
                }
                if (card && selected != null) {
                    GameCard(selected, Modifier.width(cardWidth).align(Alignment.CenterVertically).padding(end = 20.dp))
                }
            }
            hintBar()
        }
    }
}

/** The kiosk's TV in ps3.webp: its corners from the top left, clockwise, on a picture 1344 x 756. The 4:3 picture is the part from x = 189, 1008 wide. */
private val KIOSK_TV = floatArrayOf(594f, 198f, 787f, 210.5f, 787f, 336f, 594f, 340f)

/** The selected PS3 game's own icon on the kiosk's TV. Without one the TV keeps its idle picture. */
@Composable
private fun KioskScreen(game: GameInfo, narrow: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val file = game.discIconFile
    var icon by remember(file) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(file) {
        if (file == null) return@LaunchedEffect
        val request = ImageRequest.Builder(context).data(file).allowHardware(false).build()
        icon = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
    }
    val art = icon ?: return
    androidx.compose.foundation.Canvas(modifier) {
        val left = if (narrow) 189f else 0f
        val across = if (narrow) 1008f else 1344f
        // The same crop as the room behind it.
        val k = maxOf(size.width / across, size.height / 756f)
        val ox = (size.width - across * k) / 2 - left * k
        val oy = (size.height - 756f * k) / 2
        val to = FloatArray(8) { i -> KIOSK_TV[i] * k + if (i % 2 == 0) ox else oy }
        val w = 579f
        val h = 402f
        val lay = android.graphics.Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, to, 0, 4) }
        val fit = minOf(w / art.width, h / art.height)
        val iw = art.width * fit
        val ih = art.height * fit
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        drawContext.canvas.nativeCanvas.apply {
            save()
            concat(lay)
            drawRect(0f, 0f, w, h, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF05070B.toInt() })
            drawBitmap(art, null, android.graphics.RectF((w - iw) / 2, (h - ih) / 2, (w + iw) / 2, (h + ih) / 2), paint)
            restore()
        }
    }
}

/** The room, one picture per cAm game and the kiosk for every PS3 game. The old picture stays until the new one is read, so there is no black flash. */
@Composable
private fun HallPicture(game: GameInfo?, narrow: Boolean) {
    val context = LocalContext.current
    var from by remember { mutableStateOf<ImageBitmap?>(null) }
    var to by remember { mutableStateOf<ImageBitmap?>(null) }
    val mix = remember { Animatable(1f) }
    val room = if (game == null) "none" else CamGames.id(game) ?: "ps3"
    val name = room + if (narrow) "_43" else ""
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(name) {
        val request = ImageRequest.Builder(context).data("$hallArt/$name.webp").allowHardware(false).build()
        val next = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.asImageBitmap()
            ?: return@LaunchedEffect
        from = to
        mix.snapTo(if (from == null) 1f else 0f)
        to = next
        shown = name
        mix.animateTo(1f, tween(220))
        from = null
    }
    Box(Modifier.fillMaxSize()) {
        from?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        to?.let { Image(it, null, Modifier.fillMaxSize().graphicsLayer { alpha = mix.value }, contentScale = ContentScale.Crop) }
        if (game != null && room == "ps3" && shown == name) KioskScreen(game, narrow, Modifier.fillMaxSize().graphicsLayer { alpha = mix.value })
    }
}

@Composable
private fun GameList(games: List<GameInfo>, index: Int, narrow: Boolean, modifier: Modifier, onLongPress: (GameInfo) -> Unit) = BoxWithConstraints(modifier) {
    // Whole rows only: as many as fit, sharing the height.
    val gap = 4.dp
    val inside = maxHeight - 12.dp
    val fits = ((inside + gap) / 54.dp).toInt().coerceAtLeast(1)
    val row = (inside + gap) / fits - gap
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (index - 2).coerceAtLeast(0))
    // Keeps the selection in the middle rows, so what comes next is always in sight.
    LaunchedEffect(index, games.size, fits) { list.animateScrollToItem((index - fits / 2).coerceIn(0, (games.size - fits).coerceAtLeast(0))) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(start = 16.dp, top = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
        itemsIndexed(games, key = { _, g -> g.uri.toString() }) { i, g ->
            val on = i == index
            Row(
                Modifier.fillMaxWidth().height(row)
                    .then(if (on) Modifier.glow(8.dp) else Modifier)
                    .tap(onLongPress = { onLongPress(g) }) { if (on) CabinetState.play(g) else CabinetState.select(i) }
                    .padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(row - 10.dp).clip(RoundedCornerShape(5.dp)).background(Glass.copy(alpha = 0.75f))
                        .border(1.dp, HallBlue.copy(alpha = if (on) 0.9f else 0.28f), RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val id = CamGames.id(g)
                    if (id != null) {
                        AsyncImage("$hallArt/cab_$id.webp", null, Modifier.fillMaxSize().padding(2.dp))
                    } else {
                        GameCoverArt(g, Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    val name = g.displayTitle(false)
                    // A long name is set smaller, not cut.
                    val size = (if (narrow) 12f else 13f) - (if (name.length > 28) 1.5f else 0f) - (if (name.length > 36) 0.5f else 0f)
                    Text(
                        name,
                        color = Color.White.copy(alpha = if (on) 1f else 0.82f),
                        fontSize = size.sp,
                        lineHeight = (size + 2f).sp,
                        fontFamily = CamDisplay,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = Shadowed,
                    )
                    Text(
                        FACTS[CamGames.id(g)]?.board ?: "PlayStation 3",
                        color = (if (on) HallBlue else Color.White.copy(alpha = 0.55f)),
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        maxLines = 1,
                        style = Shadowed,
                    )
                }
            }
        }
    }
}

private val Shadowed = TextStyle(shadow = Shadow(Color.Black, Offset(0f, 2f), 8f))

/** A pane of dark glass with a lit blue edge. */
private fun Modifier.glow(radius: Dp) = drawBehind {
    val r = CornerRadius(radius.toPx())
    for (i in 3 downTo 1) {
        val o = i * 1.6f.dp.toPx()
        drawRoundRect(HallBlue.copy(alpha = 0.10f), Offset(-o, -o), Size(size.width + o * 2, size.height + o * 2), CornerRadius(radius.toPx() + o))
    }
    drawRoundRect(Glass.copy(alpha = 0.86f), cornerRadius = r)
    drawRoundRect(Brush.verticalGradient(listOf(HallBlue.copy(alpha = 0.22f), Color.Transparent)), cornerRadius = r)
    drawRoundRect(HallBlue, cornerRadius = r, style = Stroke(1.4f.dp.toPx()))
}

@Composable
private fun GameCard(game: GameInfo, modifier: Modifier) {
    val facts = FACTS[CamGames.id(game)]
    Column(modifier.glow(10.dp).padding(horizontal = 14.dp, vertical = 12.dp)) {
        val icon = game.discIconFile
        // The frame takes the icon's own shape (320 x 176 for nearly all), so it shows whole and without bars.
        val shape = remember(icon) {
            val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (icon != null) android.graphics.BitmapFactory.decodeFile(icon.path, size)
            if (size.outWidth > 0 && size.outHeight > 0) (size.outWidth.toFloat() / size.outHeight).coerceIn(1.5f, 2.6f) else 320f / 176f
        }
        val art = Modifier.fillMaxWidth().aspectRatio(shape).clip(RoundedCornerShape(5.dp)).background(Color.Black)
        if (icon != null) AsyncImage(icon, null, art, contentScale = ContentScale.Crop) else Box(art) { GameCoverArt(game, Modifier.fillMaxSize()) }
        Spacer(Modifier.height(9.dp))
        Text(game.displayTitle(false), color = Color.White, fontSize = 15.sp, lineHeight = 18.sp, fontFamily = CamDisplay, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(HallBlue.copy(alpha = 0.35f)))
        Spacer(Modifier.height(6.dp))
        if (facts != null) {
            Fact("Genre", facts.genre)
            if (facts.year.isNotEmpty()) Fact("Year", facts.year)
            Fact("Board", "Namco ${facts.board}")
            Fact("Controls", facts.controls)
        } else {
            Fact("System", "PlayStation 3")
        }
        com.armsx3.Romset.labels[game.uri.toString()]?.let { Fact("cAm romset", it, if (it == com.armsx3.Romset.V2) CamRed else CamOrange) }
        com.armsx3.PlayerName.labels[game.uri.toString()]?.let { Fact("Card name", it) }
    }
}

@Composable
private fun Fact(label: String, value: String, tint: Color = Color.White) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(70.dp))
        Text(value, color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The clean view has no list, so the name stands beside the cabinet. */
@Composable
private fun CleanTitle(game: GameInfo, index: Int, count: Int, narrow: Boolean) {
    Column(Modifier.padding(start = 28.dp, bottom = 8.dp).fillMaxWidth(if (narrow) 0.34f else 0.32f)) {
        Text("${index + 1}".padStart(2, '0') + " / " + "$count".padStart(2, '0'), color = HallBlue, fontSize = 12.sp, fontFamily = CamDisplay, letterSpacing = 1.sp, style = Shadowed)
        Text(
            game.displayTitle(false),
            color = Color.White,
            fontSize = if (narrow) 18.sp else 23.sp,
            lineHeight = if (narrow) 21.sp else 26.sp,
            fontFamily = CamDisplay,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            style = Shadowed,
        )
    }
}