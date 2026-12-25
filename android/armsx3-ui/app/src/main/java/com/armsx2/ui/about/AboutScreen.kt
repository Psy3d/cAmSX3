package com.armsx2.ui.about

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import com.armsx3.cabinet.CabShape as RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.armsx2.i18n.str
import com.armsx2.ui.settings.controllerFocusable
import com.armsx2.navigation.openExternalUrl
import com.armsx2.ui.common.ArmsBackdrop
import com.armsx2.ui.common.RoundAction
import com.armsx2.ui.theme.NamcoRed
import com.armsx2.R

private const val RepositoryUrl = com.armsx2.navigation.GithubUrl
private const val Armsx3RepositoryUrl = com.armsx2.navigation.Armsx3GithubUrl
private const val Rpcs3RepositoryUrl = com.armsx2.navigation.Rpcs3GithubUrl

private val Dim = Color.White.copy(alpha = 0.55f)
private val Faint = Color.White.copy(alpha = 0.32f)
private val PanelFill = Color.White.copy(alpha = 0.035f)
private val PanelEdge = Color.White.copy(alpha = 0.09f)
private val ClaudeOrange = Color(0xFFD97757)

// Label slots, label text included. "Emulator version" needs about 88 dp at 12 sp, so the left
// slot is 100 dp with 8 dp of it kept as a gap before the value.
private val LeftLabelWidth = 100.dp
private val RightLabelWidth = 84.dp
private val FactGap = 6.dp

/**
 * cAmSX3 About: built for a 16:9 landscape handheld. Left, the app icon, name, version and
 * credit; right, the system facts in two columns and the project links in a 2x2 grid. It fits
 * one screen on the Odin 3 (about 830x470 dp) and scrolls on anything shorter. The identity panel must
 * stay the shorter side: taller, it stretches the right column and pushes the last links off the screen.
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    viewModel: AboutViewModel = viewModel(),
) {
    val state = viewModel.state.value
    // openExternalUrl, not LocalUriHandler: that one crashes on a device with no browser.
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { viewModel.load() }

    ArmsBackdrop {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Side by side only on a wide screen (16:9 handhelds). A 4:3 screen or a narrow one
            // stacks: identity as a slim banner on top, then System and Projects at full width.
            val wide = maxWidth >= 760.dp && maxWidth / maxHeight >= 1.55f
            // Two fact columns need about 220 dp each; below that the facts go in one column.
            val oneFactColumn = maxWidth < 560.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                com.armsx2.ui.common.ArmsTopBar(
                    title = str("about.title"),
                    leading = { RoundAction("\u2190", str("action.back"), onBack, controllerId = "about.back") },
                )
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)) {
                val details: @Composable (Modifier) -> Unit = { m ->
                    // Wide: the column is as tall as the identity panel, so SpaceBetween lines up
                    // both bottoms. Stacked: a plain 12 dp gap.
                    Column(m, verticalArrangement = if (wide) Arrangement.SpaceBetween else Arrangement.spacedBy(12.dp)) {
                        Panel(Modifier.fillMaxWidth()) {
                            SectionLabel("System")
                            Spacer(Modifier.height(8.dp))
                            // The long ones (emulator build string, chipset) get the full width.
                            FactColumn(
                                listOf(
                                    str("about.coreVersion") to state.coreVersion,
                                    str("about.soc") to state.soc,
                                ),
                                Modifier.fillMaxWidth(),
                                labelWidth = LeftLabelWidth,
                                wrap = true,
                            )
                            Spacer(Modifier.height(FactGap))
                            val facts = listOf(
                                str("about.appVersion") to state.appVersion,
                                str("about.device") to state.device,
                                str("about.androidVersion") to state.androidVersion,
                                str("about.gpu") to state.gpu,
                                str("about.cpuCores") to state.cpu,
                                str("about.memory") to state.memory,
                                str("about.display") to state.display,
                                str("about.architecture") to state.architecture,
                            )
                            if (oneFactColumn) {
                                FactColumn(facts, Modifier.fillMaxWidth(), labelWidth = LeftLabelWidth)
                            } else {
                                val half = (facts.size + 1) / 2
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    // The left labels line up with the emulator/chipset rows above.
                                    FactColumn(facts.take(half), Modifier.weight(1f), labelWidth = LeftLabelWidth)
                                    FactColumn(facts.drop(half), Modifier.weight(1f), labelWidth = RightLabelWidth)
                                }
                            }
                        }
                        Panel(Modifier.fillMaxWidth()) {
                            SectionLabel("Projects")
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LinkTile("cAmSX3", "Psy3d/cAmSX3", Modifier.weight(1f), accent = true) {
                                        openExternalUrl(context, RepositoryUrl)
                                    }
                                    LinkTile("ARMSX3", "ARMSX2/ARMSX3", Modifier.weight(1f)) {
                                        openExternalUrl(context, Armsx3RepositoryUrl)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LinkTile("RPCS3", "RPCS3/rpcs3", Modifier.weight(1f)) {
                                        openExternalUrl(context, Rpcs3RepositoryUrl)
                                    }
                                    // Every third-party component in the APK and its license: BSD, MIT,
                                    // Apache-2.0 and the rest require their notices to ship with the binary.
                                    LinkTile(str("about.licenses.title"), "GPL-2.0 · BSD · MIT · Apache-2.0", Modifier.weight(1f), trailing = "›", onOpen = onOpenLicenses)
                                }
                            }
                        }
                    }
                }

                if (wide) {
                    // IntrinsicSize.Min: the identity panel takes the height of the right column.
                    Row(
                        Modifier.height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IdentityPanel(state.appVersion, Modifier.weight(0.78f).fillMaxHeight())
                        details(Modifier.weight(1.22f).fillMaxHeight())
                    }
                } else if (!oneFactColumn) {
                    CompactAbout(state, context, onOpenLicenses)
                } else {
                    IdentityBanner(state.appVersion, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    details(Modifier.fillMaxWidth())
                }
                }
            }
        }
    }
}

@Composable
private fun IdentityPanel(version: String, modifier: Modifier) {
    Panel(modifier) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AppIcon(88.dp)
            Spacer(Modifier.height(10.dp))
            AppName(version, TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Tagline(TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.width(36.dp).height(2.dp).background(NamcoRed))
            Spacer(Modifier.height(10.dp))
            Credits(Alignment.CenterHorizontally)
        }
    }
}

/** A 4:3 handheld (640x480 dp): identity and links side by side, the facts in two columns under them, all on one screen. */
@Composable
private fun CompactAbout(state: AboutUiState, context: android.content.Context, onOpenLicenses: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(56.dp)
                Spacer(Modifier.width(12.dp))
                Column { AppName(state.appVersion, TextAlign.Start) }
            }
            Spacer(Modifier.height(8.dp))
            Tagline(TextAlign.Start)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.width(36.dp).height(2.dp).background(NamcoRed))
            Spacer(Modifier.height(6.dp))
            Credits(Alignment.Start)
        }
        Column(Modifier.weight(1f)) {
            SectionLabel("Projects")
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val w = Modifier.fillMaxWidth()
                LinkTile("cAmSX3", "Psy3d/cAmSX3", w, accent = true, pad = 3.dp) { openExternalUrl(context, RepositoryUrl) }
                LinkTile("ARMSX3", "ARMSX2/ARMSX3", w, pad = 3.dp) { openExternalUrl(context, Armsx3RepositoryUrl) }
                LinkTile("RPCS3", "RPCS3/rpcs3", w, pad = 3.dp) { openExternalUrl(context, Rpcs3RepositoryUrl) }
                LinkTile(str("about.licenses.title"), "GPL-2.0 · BSD · MIT · Apache-2.0", w, trailing = "›", pad = 3.dp, onOpen = onOpenLicenses)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    SectionLabel("System")
    Spacer(Modifier.height(5.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        FactColumn(
            listOf(
                str("about.coreVersion") to state.coreVersion,
                str("about.appVersion") to state.appVersion,
                str("about.device") to state.device,
                str("about.androidVersion") to state.androidVersion,
                str("about.gpu") to state.gpu,
            ),
            Modifier.weight(1f), labelWidth = LeftLabelWidth, wrap = true, gap = 3.dp,
        )
        FactColumn(
            listOf(
                str("about.soc") to state.soc,
                str("about.cpuCores") to state.cpu,
                str("about.memory") to state.memory,
                str("about.display") to state.display,
                str("about.architecture") to state.architecture,
            ),
            Modifier.weight(1f), labelWidth = RightLabelWidth, wrap = true, gap = 3.dp,
        )
    }
}

/** The identity panel laid flat for a narrow screen: icon left, text beside it. */
@Composable
private fun IdentityBanner(version: String, modifier: Modifier) {
    Panel(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(84.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                AppName(version, TextAlign.Start)
                Spacer(Modifier.height(6.dp))
                Tagline(TextAlign.Start)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(36.dp).height(2.dp).background(NamcoRed))
                Spacer(Modifier.height(8.dp))
                Credits(Alignment.Start)
            }
        }
    }
}

/** The app icon itself (flat red/white), so About matches the launcher. */
@Composable
private fun AppIcon(size: androidx.compose.ui.unit.Dp) {
    Image(
        painter = painterResource(id = R.drawable.ic_camsx3_icon),
        contentDescription = "cAmSX3",
        modifier = Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(size * 0.23f)),
    )
}

@Composable
private fun AppName(version: String, align: TextAlign) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = NamcoRed)) { append("cAm") }
            withStyle(SpanStyle(color = Color.White)) { append("SX3") }
        },
        style = com.armsx3.cabinet.Leaning,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        textAlign = align,
    )
    Text(
        if (version.isBlank()) "" else "Version $version",
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = Dim,
        textAlign = align,
    )
}

@Composable
private fun Tagline(align: TextAlign) {
    Text(
        str("about.tagline"),
        fontSize = 13.sp,
        color = Color.White.copy(alpha = 0.78f),
        textAlign = align,
        lineHeight = 18.sp,
    )
}

@Composable
private fun Credits(align: Alignment.Horizontal) {
    Column(horizontalAlignment = align) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Dim)) { append("Solely maintained by ") }
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append("PsyEd") }
            },
            fontSize = 15.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Dim)) { append("with the help of ") }
                // Claude's own orange, its signature apart from the Namco red.
                withStyle(SpanStyle(color = ClaudeOrange, fontWeight = FontWeight.Bold)) { append("Claude") }
            },
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text("Built on ARMSX3 and RPCS3", fontSize = 11.sp, lineHeight = 16.sp, color = Faint)
        // User's wish (2026-12-12): jpolo1224 (ARMSX3) reworked the card name editor so no game
        // code ships in the APK.
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Faint)) { append("Card name fix by ") }
                withStyle(SpanStyle(color = Dim, fontWeight = FontWeight.Bold)) { append("jpolo1224") }
                withStyle(SpanStyle(color = Faint)) { append(" (ARMSX3)") }
            },
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
        Text("Free software · GPL-2.0", fontSize = 11.sp, lineHeight = 16.sp, color = Faint)
    }
}

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier) { Column(Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) { content() } }
}

@Composable
private fun SectionLabel(text: String) = com.armsx3.cabinet.CabHeading(text)
@Composable
private fun FactColumn(
    facts: List<Pair<String, String>>,
    modifier: Modifier,
    labelWidth: androidx.compose.ui.unit.Dp,
    wrap: Boolean = false,
    gap: androidx.compose.ui.unit.Dp = FactGap,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        facts.forEach { (label, value) ->
            // Baseline alignment: label (12 sp) and value (13 sp) sit on one line. Top alignment
            // left the values visibly higher than their labels.
            Row {
                Text(
                    label,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Dim,
                    modifier = Modifier.width(labelWidth).padding(end = 8.dp).alignByBaseline(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    value.ifBlank { "…" },
                    fontSize = 13.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 17.sp,
                    maxLines = if (wrap) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
            }
        }
    }
}

@Composable
private fun LinkTile(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    trailing: String = "↗",
    pad: androidx.compose.ui.unit.Dp = 9.dp,
    onOpen: () -> Unit,
) {
    val id = "about.link.$title"
    val lit = com.armsx3.cabinet.isLit(id)
    com.armsx3.cabinet.CabSurface(
        onClick = onOpen,
        modifier = modifier.controllerFocusable(id, onConfirm = onOpen),
        shape = RoundedCornerShape(12.dp),
        color = if (lit) Color.Transparent else Color(0xFF17171A),
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 18.dp, top = pad, bottom = pad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1)
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = if (lit) Color.White else if (accent) NamcoRed else Dim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(trailing, color = if (lit) Color.White else if (accent) NamcoRed else Dim, fontSize = 18.sp)
        }
    }
}
