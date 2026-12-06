package com.armsx2.ui.about

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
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

/**
 * cAmSX3 About: built for a 16:9 landscape handheld. Left, the app icon, name, version and
 * credit; right, the system facts in two columns and the project links in a 2x2 grid. It fits
 * one screen on the Odin 3 (about 830x470 dp) and scrolls on anything shorter.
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
            val compact = maxWidth < 600.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                // Slim header: back + title. No big pill bar, so the content gets the height.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundAction("←", str("action.back"), onBack, buttonSize = 36.dp, controllerId = "about.back")
                    Spacer(Modifier.width(14.dp))
                    Text(
                        str("about.title"),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                }
                Spacer(Modifier.height(12.dp))

                val identity: @Composable (Modifier) -> Unit = { m -> IdentityPanel(state.appVersion, m) }
                val details: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                wrap = true,
                            )
                            Spacer(Modifier.height(4.dp))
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
                            val half = (facts.size + 1) / 2
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                FactColumn(facts.take(half), Modifier.weight(1f))
                                FactColumn(facts.drop(half), Modifier.weight(1f))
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

                if (compact) {
                    identity(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    details(Modifier.fillMaxWidth())
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        identity(Modifier.weight(0.78f))
                        details(Modifier.weight(1.22f))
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
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The app icon itself (flat red/white), so About matches the launcher.
            Image(
                painter = painterResource(id = R.drawable.ic_camsx3_icon),
                contentDescription = "cAmSX3",
                modifier = Modifier.size(104.dp).clip(RoundedCornerShape(24.dp)),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = NamcoRed)) { append("cAm") }
                    withStyle(SpanStyle(color = Color.White)) { append("SX3") }
                },
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                if (version.isBlank()) "" else "Version $version",
                fontSize = 12.sp,
                color = Dim,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                str("about.tagline"),
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(12.dp))
            Box(Modifier.width(36.dp).height(2.dp).background(NamcoRed))
            Spacer(Modifier.height(12.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Dim)) { append("Made by ") }
                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append("Psy3d") }
                },
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Dim)) { append("with the help of ") }
                    // Claude's own orange, its signature apart from the Namco red.
                    withStyle(SpanStyle(color = ClaudeOrange, fontWeight = FontWeight.Bold)) { append("Claude") }
                },
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text("Built on ARMSX3 and RPCS3", fontSize = 11.sp, color = Faint)
            Text("Free software · GPL-2.0", fontSize = 11.sp, color = Faint)
        }
    }
}

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = PanelFill,
        border = BorderStroke(1.dp, PanelEdge),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) { content() }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = NamcoRed,
        letterSpacing = 1.6.sp,
    )
}

@Composable
private fun FactColumn(facts: List<Pair<String, String>>, modifier: Modifier, wrap: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        facts.forEach { (label, value) ->
            Row(verticalAlignment = Alignment.Top) {
                Text(label, fontSize = 12.sp, color = Dim, modifier = Modifier.width(92.dp).padding(top = 1.dp), maxLines = 1)
                Text(
                    value.ifBlank { "…" },
                    fontSize = 13.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 17.sp,
                    maxLines = if (wrap) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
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
    onOpen: () -> Unit,
) {
    Surface(
        onClick = onOpen,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (accent) NamcoRed.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f),
        border = BorderStroke(1.dp, if (accent) NamcoRed.copy(alpha = 0.55f) else PanelEdge),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1)
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = if (accent) NamcoRed else Dim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(trailing, color = if (accent) NamcoRed else Dim, fontSize = 18.sp)
        }
    }
}
