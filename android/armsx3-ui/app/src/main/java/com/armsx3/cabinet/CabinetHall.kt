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

/**
 * Which home screen is on: the LED wall until the player switches (Y, or Settings > App). It is saved, so the
 * app opens on the one used last. Also how much of the hall is on show.
 */
object HomeLook {
    private const val KEY_HALL = "camsx3.home.hall"
    private const val KEY_CLEAN = "camsx3.home.hall.clean"

    private val hallState by lazy { mutableStateOf(read(KEY_HALL, false)) }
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

/** Where the icons are made up, off the main thread; the PC previews do it in place. */
internal var hallWork: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default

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

/** Where the player's own icon goes: seen through the play screen, seen through a board or sign above it, lettered onto a lit sign, or on the kiosk's TV. */
private enum class Lay { Screen, Board, Sign, Tv }

/**
 * One place for the icon. [cut]: the part of the icon it shows (left, top, right, bottom, 0 to 1). [at]: corners from the
 * top left, clockwise, on a picture 1344 x 756; the 4:3 picture is the part from x = 189, 1008 wide. [glow]: middle and edge colour behind a logo.
 */
private class Spot(val lay: Lay, val cut: FloatArray, vararg val at: Float, val glow: IntArray = IntArray(2)) {
    private fun side(a: Int, b: Int) = kotlin.math.hypot(at[a * 2] - at[b * 2], at[a * 2 + 1] - at[b * 2 + 1])

    /** Width over height. */
    val shape = (side(0, 1) + side(3, 2)) / (side(0, 3) + side(1, 2))
}

/**
 * The pictures hold no game's logo: the front cabinet's screens are holes and its lit sign is blank. They take ICON0 from
 * the player's own copy of the game. Tuned by hand for each game in hall-art/logo-free/patch_kotlin.py, which writes this table.
 */
private val SPOTS = mapOf(
    "DBZBR0000" to listOf(
        Spot(Lay.Board, floatArrayOf(0.04f, 0f, 0.96f, 0.87f), 584.8f, 106.6f, 775.6f, 120.7f, 769f, 205.7f, 581.6f, 199.2f),
        Spot(Lay.Screen, floatArrayOf(0.11f, 0f, 0.89f, 0.95f), 583.7f, 275.5f, 745.1f, 274.4f, 761.4f, 387.8f, 601.2f, 396.5f),
    ),
    "DE4D00000" to listOf(
        Spot(Lay.Board, floatArrayOf(0.04f, 0.1f, 0.96f, 0.6f), 608.7f, 106.4f, 854f, 127.1f, 843.1f, 190.3f, 606.5f, 177.2f),
        Spot(Lay.Screen, floatArrayOf(0.05f, 0f, 0.95f, 1f), 631.6f, 206.7f, 812.5f, 214.3f, 810.4f, 340.7f, 631.6f, 342.9f),
    ),
    "DPSE00000" to listOf(
        Spot(Lay.Board, floatArrayOf(0.005f, 0.03f, 0.995f, 0.965f), 648.2f, 114.1f, 778.1f, 120.4f, 775.2f, 210.9f, 645.2f, 205.1f, glow = intArrayOf(0xFF125E6B.toInt(), 0xFF062B35.toInt())),
        Spot(Lay.Screen, floatArrayOf(0.005f, 0.03f, 0.995f, 0.965f), 597.9f, 234.4f, 790.7f, 244.1f, 792f, 372.8f, 600.8f, 382.4f, glow = intArrayOf(0xFF125E6B.toInt(), 0xFF062B35.toInt())),
    ),
    "EXVSFB000" to listOf(
        Spot(Lay.Sign, floatArrayOf(0.018f, 0.055f, 0.98f, 0.93f), 558.1f, 98.8f, 763.9f, 126.1f, 751.3f, 230.1f, 545.5f, 216.4f),
        Spot(Lay.Screen, floatArrayOf(0.018f, 0.055f, 0.98f, 0.93f), 568.6f, 261.6f, 747.1f, 264.7f, 761.8f, 385.5f, 581.2f, 397f, glow = intArrayOf(0xFF1C48A6.toInt(), 0xFF0A1E50.toInt())),
    ),
    "RZST00000" to listOf(
        Spot(Lay.Board, floatArrayOf(0.12f, 0.5f, 1f, 0.98f), 539.3f, 99.7f, 807.1f, 123.5f, 800.6f, 190.4f, 535f, 168.8f),
        Spot(Lay.Screen, floatArrayOf(0.08f, 0f, 0.97f, 1f), 550.1f, 195.8f, 784.4f, 211f, 786.6f, 358.9f, 552.2f, 364.8f),
    ),
    "SZAKB0000" to listOf(
        Spot(Lay.Screen, floatArrayOf(0.08f, 0f, 0.92f, 1f), 577.7f, 222.7f, 775.8f, 230.8f, 781.5f, 355.4f, 583.5f, 364.2f),
    ),
    "T6AR00000" to listOf(
        Spot(Lay.Sign, floatArrayOf(0.06f, 0.06f, 0.94f, 0.925f), 609.2f, 102.7f, 804.6f, 119.2f, 803.1f, 192.3f, 606.9f, 180.8f),
        Spot(Lay.Screen, floatArrayOf(0.06f, 0.06f, 0.94f, 0.925f), 594.2f, 245f, 763.1f, 250f, 776.2f, 366.2f, 606.2f, 371.9f, glow = intArrayOf(0xFF8F3C0E.toInt(), 0xFF3E1505.toInt())),
    ),
    "T6BR00000" to listOf(
        Spot(Lay.Sign, floatArrayOf(0.09f, 0.06f, 0.905f, 0.93f), 609.2f, 102.7f, 804.6f, 119.2f, 803.1f, 192.3f, 606.9f, 180.8f),
        Spot(Lay.Screen, floatArrayOf(0.09f, 0.06f, 0.905f, 0.93f), 594.2f, 245f, 763.1f, 250f, 776.2f, 366.2f, 606.2f, 371.9f, glow = intArrayOf(0xFF8E1712.toInt(), 0xFF3E0707.toInt())),
    ),
    "TAIKOGRN0" to listOf(
        Spot(Lay.Screen, floatArrayOf(0.09f, 0f, 0.91f, 1f), 603.1f, 263.5f, 743.8f, 267.3f, 746.2f, 364.2f, 603.1f, 370f),
    ),
    "TTT2A0000" to listOf(
        Spot(Lay.Sign, floatArrayOf(0.035f, 0.025f, 0.985f, 0.975f), 609.2f, 102.7f, 804.6f, 119.2f, 803.1f, 192.3f, 606.9f, 180.8f),
        Spot(Lay.Screen, floatArrayOf(0.035f, 0.025f, 0.985f, 0.975f), 594.2f, 245f, 763.1f, 250f, 776.2f, 366.2f, 606.2f, 371.9f, glow = intArrayOf(0xFF0E6F69.toInt(), 0xFF052F32.toInt())),
    ),
    "TTT2U0000" to listOf(
        Spot(Lay.Sign, floatArrayOf(0.005f, 0.135f, 0.982f, 0.865f), 609.2f, 102.7f, 804.6f, 119.2f, 803.1f, 192.3f, 606.9f, 180.8f),
        Spot(Lay.Screen, floatArrayOf(0.005f, 0.135f, 0.982f, 0.865f), 594.2f, 245f, 763.1f, 250f, 776.2f, 366.2f, 606.2f, 371.9f, glow = intArrayOf(0xFF5C2B92.toInt(), 0xFF281046.toInt())),
    ),
    "ps3" to listOf(Spot(Lay.Tv, floatArrayOf(0f, 0f, 1f, 1f), 594f, 198f, 787f, 210.5f, 787f, 336f, 594f, 340f)),
)

/** A room ready to draw: the picture, and the player's icon made up for every place on the cabinet. */
private class Room(val picture: ImageBitmap, val art: List<Pair<Spot, android.graphics.Bitmap>>)

/** Makes up the icon for one place, so that it has no black bars: a picture is cut to the place, a logo on black gets a glow in the cabinet's colour. */
private fun makeUp(icon: android.graphics.Bitmap, spot: Spot): android.graphics.Bitmap {
    val w = 640
    val h = (w / spot.shape).toInt().coerceIn(120, 640)
    val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val smooth = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    if (spot.lay == Lay.Tv) {
        // Any PS3 game: the icon keeps its shape.
        canvas.drawColor(0xFF05070B.toInt())
        val k = minOf(w / icon.width.toFloat(), h / icon.height.toFloat())
        canvas.drawBitmap(icon, null, android.graphics.RectF((w - icon.width * k) / 2, (h - icon.height * k) / 2, (w + icon.width * k) / 2, (h + icon.height * k) / 2), smooth)
        return out
    }
    val cut = android.graphics.Rect((spot.cut[0] * icon.width).toInt(), (spot.cut[1] * icon.height).toInt(), (spot.cut[2] * icon.width).toInt(), (spot.cut[3] * icon.height).toInt())
    val logo = logoOf(icon)
    if (logo == null) {
        canvas.drawBitmap(icon, cut, android.graphics.Rect(0, 0, w, h), smooth)
        return out
    }
    if (spot.lay != Lay.Sign) {
        // The cabinet's own colour behind it: bright in the middle, deep but never black at the edge.
        canvas.drawPaint(android.graphics.Paint().apply { shader = android.graphics.RadialGradient(w / 2f, h / 2f, w * 0.62f, spot.glow[0], spot.glow[1], android.graphics.Shader.TileMode.CLAMP) })
    }
    // As wide as the place, up to a quarter taller than drawn, never over the edge.
    val natural = cut.height() / cut.width().toFloat()
    val wide = minOf(w * 0.95f, h * 0.90f / natural)
    val tall = minOf(wide * natural * if (spot.lay == Lay.Screen) 1.25f else 1.1f, h * 0.90f)
    val to = android.graphics.RectF((w - wide) / 2, (h - tall) / 2, (w + wide) / 2, (h + tall) / 2)
    val dark = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).drawBitmap(logo, cut, to, smooth) }
    val at = IntArray(2)
    val edge = dark.extractAlpha(android.graphics.Paint().apply { maskFilter = android.graphics.BlurMaskFilter(16f, android.graphics.BlurMaskFilter.Blur.NORMAL) }, at)
    val black = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
    repeat(2) { canvas.drawBitmap(edge, at[0].toFloat(), at[1].toFloat(), black) }
    canvas.drawBitmap(dark, 0f, 0f, smooth)
    return out
}

/** The logo cut out of an icon on black, or null when the icon is a picture. */
private fun logoOf(icon: android.graphics.Bitmap): android.graphics.Bitmap? {
    val w = icon.width
    val h = icon.height
    if (h < 16) return null
    val px = IntArray(w * h).also { icon.getPixels(it, 0, w, 0, 0, w, h) }
    fun edge(rows: IntRange) = rows.sumOf { y -> (0 until w).sumOf { x -> px[y * w + x].let { maxOf(it shr 16 and 255, it shr 8 and 255, it and 255) } } } / (255.0 * w * rows.count())
    if (edge(0..3) + edge(h - 4 until h) >= 0.05) return null
    for (i in px.indices) {
        val p = px[i]
        val light = maxOf(p shr 16 and 255, p shr 8 and 255, p and 255) / 255f
        px[i] = ((light * 3.5f - 0.25f).coerceIn(0f, 1f) * 255).toInt() shl 24 or (p and 0xFFFFFF)
    }
    return android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888)
}

/** The made-up icons in perspective on their places. */
@Composable
private fun Icons(art: List<Pair<Spot, android.graphics.Bitmap>>, narrow: Boolean) {
    if (art.isEmpty()) return
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val left = if (narrow) 189f else 0f
        val across = if (narrow) 1008f else 1344f
        // The same crop as the picture's.
        val k = maxOf(size.width / across, size.height / 756f)
        val ox = (size.width - across * k) / 2 - left * k
        val oy = (size.height - 756f * k) / 2
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        for ((spot, icon) in art) {
            val to = FloatArray(8) { i -> spot.at[i] * k + if (i % 2 == 0) ox else oy }
            val w = icon.width.toFloat()
            val h = icon.height.toFloat()
            drawContext.canvas.nativeCanvas.drawBitmap(icon, android.graphics.Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, to, 0, 4) }, paint)
        }
    }
}
@Composable
private fun RoomView(room: Room, narrow: Boolean, modifier: Modifier) = Box(modifier.fillMaxSize().background(Color(0xFF05070B))) {
    Icons(room.art.filter { it.first.lay == Lay.Screen || it.first.lay == Lay.Board }, narrow)
    Image(room.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Icons(room.art.filter { it.first.lay == Lay.Sign || it.first.lay == Lay.Tv }, narrow)
}

/** The room, one picture per cAm game and the kiosk for every PS3 game. The old one stays until the new one is read, so there is no black flash. */
@Composable
private fun HallPicture(game: GameInfo?, narrow: Boolean) {
    val context = LocalContext.current
    var from by remember { mutableStateOf<Room?>(null) }
    var to by remember { mutableStateOf<Room?>(null) }
    val mix = remember { Animatable(1f) }
    val name = if (game == null) "none" else CamGames.id(game) ?: "ps3"
    val file = game?.discIconFile
    LaunchedEffect(name, file, narrow) {
        suspend fun read(data: Any) = ((context.imageLoader.execute(ImageRequest.Builder(context).data(data).allowHardware(false).build()) as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        val picture = read("$hallArt/$name${if (narrow) "_43" else ""}.webp") ?: return@LaunchedEffect
        val icon = file?.let { read(it) }
        val art = if (icon == null) emptyList() else kotlinx.coroutines.withContext(hallWork) { SPOTS[name].orEmpty().map { it to makeUp(icon, it) } }
        val next = Room(picture.asImageBitmap(), art)
        from = to
        mix.snapTo(if (from == null) 1f else 0f)
        to = next
        mix.animateTo(1f, tween(220))
        from = null
    }
    Box(Modifier.fillMaxSize()) {
        from?.let { RoomView(it, narrow, Modifier) }
        to?.let { RoomView(it, narrow, Modifier.graphicsLayer { alpha = mix.value }) }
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