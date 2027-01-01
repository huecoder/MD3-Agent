package dev.huecoder.md3agent.feature.recap

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.recap.RecapAgent
import dev.huecoder.md3agent.data.recap.RecapBook
import dev.huecoder.md3agent.data.recap.RecapModelName
import dev.huecoder.md3agent.data.recap.RecapNumbers
import dev.huecoder.md3agent.data.recap.RecapStats
import dev.huecoder.md3agent.llm.models.ModelFamily
import dev.huecoder.md3agent.ui.components.VendorGlyph
import java.time.format.TextStyle
import kotlin.math.max
import kotlin.math.sin

const val LETTER_SIGNED = 5_800

@Composable
fun BoxScope.RecapPageContent(page: RecapPage, state: RecapState, onNext: () -> Unit) {
    val stats = state.stats ?: return
    when (page) {
        RecapPage.COVER -> CoverPage(stats, onNext)
        RecapPage.TOKENS -> TokensPage(stats)
        RecapPage.AGENTS -> AgentsPage(stats.agents.take(3))
        RecapPage.MESSAGES -> MessagesPage(stats)
        RecapPage.TOGETHER -> TogetherPage(stats)
        RecapPage.WORDS -> WordsPage(stats)
        RecapPage.MODEL -> ModelPage(stats)
        RecapPage.DEEDS -> DeedsPage(stats)
        RecapPage.TYPE -> TypePage(state)
        RecapPage.SURPRISE -> SurprisePage(onNext)
        RecapPage.LETTER -> LetterPage(state.story?.letter.orEmpty(), onNext)
        RecapPage.THANKS -> ThanksPage(stats.agents.take(3))
        RecapPage.CARD -> CardPage(state)
    }
}

private fun String.caps(): String = uppercase(java.util.Locale.forLanguageTag(Locale.current.toLanguageTag()))

@Composable
private fun wideLines(id: Int, vararg args: Any): List<String> = stringResource(id, *args).split('\n').map { it.trim().caps() }.filter(String::isNotEmpty)

@Composable
private fun CoverPage(stats: RecapStats, onNext: () -> Unit) {
    val palette = LocalRecapPalette.current
    Wide(stringResource(R.string.recap_cover_your).caps(), 150, MARGIN, 200, CONTENT, 168, palette.main.text)
    Wide(stats.season.year.toString(), 450, 140, 380, 204, 124, palette.main.text)
    val clock = LocalRecapClock.current
    RecapBot(
        palette.main, 74, 442, 116,
        modifier = Modifier.graphicsLayer { translationX = (RecapSpring.settle(clock.now - 600) - 1f) * 160.dp.toPx() },
        glances = listOf(Glance(1_900, 230, 260), Glance(2_700, 260, 420), ToUser(3_500), Glance(5_600, 180, 720)),
        hops = listOf(4_000),
        wanderAfter = 7_000,
    )
    Caption(stringResource(R.string.recap_cover_note), 1_100, 520, palette.main.text)
    BigButton(stringResource(R.string.recap_next), 1_500, onNext, palette.main)
}

@Composable
private fun TokensPage(stats: RecapStats) {
    val palette = LocalRecapPalette.current
    val main = palette.main
    RecapBot(
        main, 180, 164, 152,
        dance = 200..3_200,
        glances = listOf(Glance(3_400, 290, 360), Glance(4_700, 180, 620), ToUser(6_600)),
        hops = listOf(6_700),
    )
    Wide("+" + RecapNumbers.short(stats.tokens), 600, MARGIN, 256, 148, 84, main.text)
    val used = wideLines(R.string.recap_tokens_used)
    WideStack(used, 750, MARGIN, 352, 148, 112, 12, main.text)
    val agents = stats.agents.take(3)
    val tones = agentTones(agents)
    val most = agents.first().tokens.coerceAtLeast(1)
    agents.forEachIndexed { index, agent ->
        val y = 252 + index * 72
        val at = 1_700 + index * 200
        Row(Modifier.place(180, y, 164, 26).rise(at), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(agent.profile.name, tones[index].text, Modifier.weight(1f), size = 20)
            Label(RecapNumbers.short(agent.tokens), tones[index].text, size = 20)
        }
        GrowingBar(at + 50, max(0.1f, agent.tokens / most.toFloat()), tones[index].text, palette.track, Modifier.place(180, y + 28, 164, 40).rise(at), corner = 16)
    }
    Caption(stringResource(R.string.recap_tokens_written, RecapNumbers.short(stats.writtenTokens)), 3_800, 488, palette.amber.text)
    val book = when (val book = RecapBook.of(stats.writtenTokens)) {
        is RecapBook.WarAndPeace -> wideLines(R.string.recap_book_war_and_peace, RecapNumbers.short(book.copies))
        is RecapBook.LittlePrince -> wideLines(R.string.recap_book_little_prince, RecapNumbers.short(book.copies))
        RecapBook.Page -> wideLines(R.string.recap_book_page)
    }
    WideStack(book, 4_000, MARGIN, 528, CONTENT, 228, 12, palette.amber.text, step = 250)
}

@Composable
private fun AgentsPage(agents: List<RecapAgent>) {
    val palette = LocalRecapPalette.current
    val clock = LocalRecapClock.current
    val tones = agentTones(agents)
    Wide(stringResource(R.string.recap_agents_title).caps(), 100, MARGIN, 88, CONTENT, 40, palette.main.text)
    class Spot(val rank: Int, val x: Int, val height: Int, val size: Int, val glances: List<Glance>)
    val spots = listOf(
        Spot(2, 16, 248, 88, listOf(ToUser(300), Glance(800, 292, 394), Glance(1_250, 180, 296), Glance(3_900, 292, 394), Glance(4_500, 180, 296), ToUser(6_050))),
        Spot(1, 240, 336, 90, listOf(ToUser(750), Glance(1_250, 180, 296), Glance(3_700, 68, 480), Glance(4_700, 180, 296), ToUser(5_900))),
        Spot(0, 128, 424, 104, listOf(ToUser(1_200), Glance(2_600, 292, 394), Glance(3_500, 68, 480), ToUser(4_500))),
    )
    spots.forEachIndexed { order, spot ->
        val agent = agents[spot.rank]
        val tone = tones[spot.rank]
        val at = 300 + order * 450
        val top = STAGE_HEIGHT - spot.height
        val center = top - PODIUM_GAP - spot.size / 2
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = (1f - RecapSpring.settle(clock.now - at)) * (spot.height + 400).dp.toPx() }) {
            Box(Modifier.place(spot.x, top, 104, spot.height + PODIUM_DEPTH).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(tone.text)) {
                Wide("#${spot.rank + 1}", 0, 20, 24, 64, 48, tone.face)
                Column(Modifier.place(6, 88, 92).rise(at + 250), horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(RecapNumbers.short(agent.tokens), tone.face, size = 26, weight = FontWeight.ExtraBold)
                    Label(stringResource(R.string.recap_tokens), tone.face, size = 18, smallest = 12, weight = FontWeight.SemiBold)
                    Label(pluralStringResource(R.plurals.recap_chats, agent.chats, RecapNumbers.short(agent.chats)), tone.face, size = 18, smallest = 12, weight = FontWeight.SemiBold)
                }
            }
            RecapBot(tone, spot.x + 52, center, spot.size, profile = agent.profile, glances = spot.glances)
        }
        Box(Modifier.place(spot.x, center - spot.size / 2 - 64, 104, 56).rise(at + 250), contentAlignment = Alignment.BottomCenter) {
            Label(agent.profile.name, tone.text, size = 22, smallest = 13, lines = 2, align = TextAlign.Center)
        }
    }
}

@Composable
private fun MessagesPage(stats: RecapStats) {
    val palette = LocalRecapPalette.current
    RecapBot(
        palette.main, 48, 116, 60,
        glances = listOf(Glance(800, 200, 250), Glance(1_450, 200, 450), Glance(2_100, 200, 650), ToUser(3_200)),
        hops = listOf(3_200),
        wanderAfter = 4_800,
    )
    Caption(stringResource(R.string.recap_messages_title), 100, 101, palette.main.text, x = 92, width = 252)
    listOf(
        Triple(stats.userMessages, R.string.recap_messages_user, palette.pink),
        Triple(stats.agentMessages, R.string.recap_messages_agent, palette.main),
        Triple(stats.turns, R.string.recap_turns, palette.green),
    ).forEachIndexed { index, (count, label, tone) ->
        StatCard(300 + index * 650, MARGIN, 160 + index * 200, CONTENT, 192, RecapNumbers.short(count), stringResource(label), tone, numberHeight = 103)
    }
}

@Composable
private fun StatCard(at: Int, x: Int, y: Int, width: Int, height: Int, number: String, label: String, tone: RecapTone, numberHeight: Int, numberWidth: Int = width - 48) {
    RecapCard(at, x, y, width, height, tone.container) {
        Wide(number, at + 100, 24, 24, numberWidth, numberHeight, tone.ink)
        Label(label, tone.ink, Modifier.place(24, 24 + numberHeight + 10, width - 40, CAPTION_HEIGHT).rise(at + 200), smallest = 13)
    }
}

@Composable
private fun TogetherPage(stats: RecapStats) {
    val palette = LocalRecapPalette.current
    val locale = java.util.Locale.forLanguageTag(Locale.current.toLanguageTag())
    fun monthName(month: java.time.Month) = month.getDisplayName(TextStyle.SHORT_STANDALONE, locale).trimEnd('.')
    Caption(stringResource(R.string.recap_met_on), 100, 88, palette.main.text)
    Wide(monthName(stats.since.month).caps(), 200, MARGIN, 128, CONTENT, 148, palette.main.text)
    Wide(stats.since.dayOfMonth.toString(), 450, MARGIN, 288, 204, 148, palette.main.text)
    RecapBot(
        palette.main, 286, 362, 116,
        glances = listOf(Glance(0, 120, 340), Glance(1_500, 180, 520), ToUser(3_200)),
        hops = listOf(3_200),
    )
    Caption(stringResource(R.string.recap_together_for), 1_300, 460, palette.main.text)
    Wide(pluralStringResource(R.plurals.recap_days, stats.days, stats.days).caps(), 1_450, MARGIN, 500, CONTENT, 112, palette.main.text)
    val tones = listOf(palette.pink, palette.main, palette.green)
    val few = stats.months.size < 4
    val columns = if (few) stats.months.size else 6
    val width = (CONTENT - 8 * (columns - 1)) / columns
    stats.months.forEachIndexed { index, month ->
        val tone = if (few) tones[index] else tones[(index / 4) % tones.size]
        RecapCard(2_200 + index * if (few) 140 else 50, MARGIN + index % columns * (width + 8), 632 + if (few) 0 else index / columns * 66, width, if (few) 108 else 58, tone.container, if (few) 28 else 18) {
            Column(Modifier.align(Alignment.Center).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Label(monthName(month.month.month), tone.ink, size = if (few) 25 else 18, smallest = 11)
                if (few) Label(pluralStringResource(R.plurals.recap_days, month.days, month.days), tone.ink, size = 20, smallest = 13, weight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun WordsPage(stats: RecapStats) {
    val palette = LocalRecapPalette.current
    val mine = stats.userWords.map { it.caps() }
    val theirs = stats.agentWords.map { it.caps() }
    Caption(stringResource(R.string.recap_words_user), 100, 88, palette.pink.text)
    WideStack(mine, 250, MARGIN, 130, CONTENT, 262, 10, palette.pink.text)
    Caption(stringResource(R.string.recap_words_agent), 2_200, 416, palette.main.text)
    val glances = listOf(Glance(0, 180, 200), Glance(2_400, 100, 514), ToUser(4_600))
    if (theirs.first().length < SHORT_WORD) {
        Wide(theirs.first(), 2_400, MARGIN, 458, 204, 112, palette.main.text)
        WideStack(theirs.drop(1), 2_520, MARGIN, 582, CONTENT, 174, 12, palette.main.text)
        RecapBot(palette.main, 286, 514, 112, glances = glances, wanderAfter = 5_600)
    } else {
        WideStack(theirs, 2_400, MARGIN, 458, CONTENT, 210, 12, palette.main.text)
        RecapBot(palette.main, 180, 718, 72, glances = glances, wanderAfter = 5_600)
    }
}

@Composable
private fun ModelPage(stats: RecapStats) {
    val palette = LocalRecapPalette.current
    val top = stats.models.first()
    val family = ModelFamily.detect(top.id)
    RecapCard(100, MARGIN, 88, 72, 72, palette.main.container, corner = 24) {
        VendorGlyph(family, Modifier.align(Alignment.Center), size = 40.dp, tint = palette.main.ink)
    }
    Column(Modifier.place(100, 88, 244, 72).rise(150), verticalArrangement = Arrangement.Center) {
        Label(stringResource(R.string.recap_model_title), palette.main.text)
        family?.let { Label(it.vendor.displayName, palette.main.text, size = 20, weight = FontWeight.SemiBold) }
    }
    val words = RecapModelName.words(top.id).map { it.caps() }
    val glances = listOf(Glance(0, 160, 220), Glance(1_500, 160, 560), ToUser(3_600))
    when {
        words.size == 2 && words.sumOf { it.length } < 9 -> {
            Wide(words[0], 350, MARGIN, 180, CONTENT, 120, palette.main.text)
            Wide(words[1], 500, MARGIN, 312, 204, 120, palette.main.text)
            RecapBot(palette.main, 286, 372, 112, glances = glances, hops = listOf(3_600))
        }
        words.size == 1 -> {
            WideStack(words, 350, MARGIN, 180, CONTENT, 150, 10, palette.main.text)
            RecapBot(palette.main, 180, 386, 92, glances = glances, hops = listOf(3_600))
        }
        else -> WideStack(rememberBrokenWords(words.take(MODEL_WORDS), CONTENT, 252, 10), 350, MARGIN, 180, CONTENT, 252, 10, palette.main.text)
    }
    stats.models.forEachIndexed { index, model ->
        val tone = palette.ranked[index]
        val y = 460 + index * 100
        val at = 1_200 + index * 180
        Row(Modifier.place(MARGIN, y, CONTENT, 30).rise(at), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VendorGlyph(ModelFamily.detect(model.id), size = 24.dp, tint = tone.text)
            Label(RecapModelName.plain(model.id), tone.text, Modifier.weight(1f), size = 22, smallest = 16)
            Label("${model.percent}%", tone.text, size = 22)
        }
        GrowingBar(at + 50, model.percent / 100f, tone.text, palette.track, Modifier.place(MARGIN, y + 36, CONTENT, 48).rise(at), corner = 18)
    }
}

@Composable
private fun DeedsPage(stats: RecapStats) {
    val palette = LocalRecapPalette.current
    Caption(stringResource(R.string.recap_deeds_title), 100, 88, palette.main.text)
    val deeds = listOf(
        Triple(stats.deeds.files, R.plurals.recap_files, palette.main),
        Triple(stats.deeds.searches, R.plurals.recap_searches, palette.green),
        Triple(stats.deeds.reminders, R.plurals.recap_reminders, palette.pink),
        Triple(stats.deeds.phoneActions, R.plurals.recap_phone_actions, palette.amber),
    ).filter { it.first > 0 }
    val half = (CONTENT - 8) / 2
    val places = when (deeds.size) {
        1, 2 -> listOf(Triple(MARGIN, 132, CONTENT), Triple(MARGIN, 340, CONTENT))
        else -> listOf(Triple(MARGIN, 132, CONTENT), Triple(MARGIN, 340, half), Triple(MARGIN + half + 8, 340, half), Triple(MARGIN, 548, CONTENT))
    }
    deeds.forEachIndexed { index, (count, label, tone) ->
        val (x, y, width) = places[index]
        StatCard(300 + index * 250, x, y, width, 200, RecapNumbers.short(count), pluralStringResource(label, count), tone, numberHeight = 111, numberWidth = if (index == 0) 148 else width - 48)
    }
    RecapBot(
        deeds.first().third, 266, 212, 108,
        onCard = true,
        at = 600,
        glances = listOf(Glance(900, 100, 420), Glance(1_400, 270, 440), Glance(1_900, 180, 640), ToUser(3_400)),
        hops = listOf(3_400),
    )
}

@Composable
private fun TypePage(state: RecapState) {
    val palette = LocalRecapPalette.current
    val story = remember { state.story }
    RecapBot(palette.main, 180, 160, 144, dance = 200..3_200, glances = listOf(ToUser(3_300)), hops = listOf(4_300), wanderAfter = 5_500)
    Caption(stringResource(R.string.recap_type_title), 600, 248, palette.main.text)
    val title = story?.type ?: stringResource(state.kind.title)
    val lines = rememberBrokenWords(title.caps().split(' ').filter(String::isNotBlank), CONTENT, 208, 12)
    val end = WideStack(lines, 800, MARGIN, 290, CONTENT, 208, 12, palette.main.text)
    Column(Modifier.place(MARGIN, end + 16, CONTENT), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Label(story?.about ?: stringResource(state.kind.about), palette.main.text, Modifier.rise(2_000).heightIn(max = 112.dp), size = 22, smallest = 16, lines = 4, weight = FontWeight.SemiBold)
        FlowRow(Modifier.rise(2_800), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxLines = 2) {
            (story?.interests ?: state.stats?.userWords.orEmpty()).forEach { interest ->
                Box(Modifier.height(48.dp).clip(CircleShape).background(palette.chip).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    Label(interest.replaceFirstChar(Char::titlecase), palette.main.text, size = 20)
                }
            }
        }
    }
}

@Composable
private fun SurprisePage(onNext: () -> Unit) {
    val palette = LocalRecapPalette.current
    val clock = LocalRecapClock.current
    WideStack(wideLines(R.string.recap_surprise), 200, MARGIN, 88, CONTENT, 232, 12, palette.main.text, step = 250)
    RecapBot(
        palette.main, 180, 456, 184,
        modifier = Modifier.graphicsLayer {
            val rummage = (clock.now - 2_300).coerceIn(0f, 700f)
            if (rummage > 0f && rummage < 700f) translationX = sin(rummage / 700f * 4 * HALF_TURN) * 7.dp.toPx()
        },
        glances = listOf(ToUser(0), Glance(1_200, 330, 420), Glance(1_450, 30, 420), ToUser(1_700), Glance(3_800, 180, 700), ToUser(4_500), Glance(8_500, 180, 700), ToUser(9_700)),
        hops = listOf(3_800),
        turn = { HALF_TURN * (RecapSpring.settle(clock.now - 1_700, TURN_STIFFNESS) + RecapSpring.settle(clock.now - 3_100, TURN_STIFFNESS)).let { if (it > 1.995f) 0f else it } },
    )
    Box(
        Modifier.place(80, 520, 200, 136).graphicsLayer {
            val out = RecapSpring.settle(clock.now - 3_800)
            alpha = if (clock.now >= 3_800) 1f else 0f
            translationY = (1f - out) * -60.dp.toPx() + RecapSpring.hop(clock.now - 4_500, -24.dp.toPx())
            scaleX = 0.45f + 0.55f * out
            scaleY = scaleX
        }.clip(RoundedCornerShape(24.dp)).background(palette.paper.container)
            .drawBehind {
                val flap = Path().apply {
                    moveTo(14.dp.toPx(), 20.dp.toPx())
                    lineTo(82.dp.toPx(), 76.dp.toPx())
                    quadraticTo(100.dp.toPx(), 90.dp.toPx(), 118.dp.toPx(), 76.dp.toPx())
                    lineTo(186.dp.toPx(), 20.dp.toPx())
                }
                drawPath(flap, palette.paper.ink.copy(alpha = 0.35f), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
            }
            .clickable { if (clock.now >= 3_800) onNext() },
    ) {
        RecapBot(palette.main.copy(text = palette.main.ink, face = palette.main.container), 100, 72, 44, interactive = false)
    }
    BigButton(stringResource(R.string.recap_open), 4_500, onNext, palette.main)
}

@Composable
private fun LetterPage(letter: String, onNext: () -> Unit) {
    val palette = LocalRecapPalette.current
    val clock = LocalRecapClock.current
    val (body, signature) = remember(letter) { splitSignature(letter) }
    RecapCard(60, MARGIN, 88, CONTENT, 580, palette.paper.container, corner = 40) {
        Label(
            body,
            palette.paper.ink,
            Modifier.place(24, 24, 280, LETTER_BOT_TOP - LETTER_BOT_ROOM - 24).graphicsLayer { alpha = RecapSpring.fade((clock.now - 500) / 4f) },
            size = 21,
            smallest = 11,
            lines = 60,
            weight = FontWeight.Medium,
        )
        Label(signature, palette.paper.ink, Modifier.place(24, 516, 176, 40).rise(1_600), size = 28, smallest = 15, weight = FontWeight.ExtraBold)
    }
    RecapBot(
        RecapTone(palette.paper.container, palette.paper.ink, palette.paper.ink, palette.paper.container), 276, 88 + LETTER_BOT_TOP + LETTER_BOT_SIZE / 2, LETTER_BOT_SIZE,
        at = 700,
        glances = listOf(Glance(700, 120, 180), Glance(2_500, 140, 330), Glance(4_200, 140, 470), ToUser(LETTER_SIGNED)),
        hops = listOf(LETTER_SIGNED),
        happy = LETTER_SIGNED..LETTER_SIGNED + 1_100,
    )
    BigButton(stringResource(R.string.recap_next), 2_200, onNext, palette.main)
}

internal fun splitSignature(letter: String): Pair<String, String> {
    val lines = letter.trim().lines()
    val last = lines.last().trim()
    val signed = lines.size > 1 && last.length <= SIGNATURE_CHARS
    return if (signed) lines.dropLast(1).joinToString("\n").trim() to last else letter.trim() to ""
}

@Composable
private fun ThanksPage(agents: List<RecapAgent>) {
    val palette = LocalRecapPalette.current
    val end = WideStack(wideLines(R.string.recap_thanks), 150, MARGIN, 88, CONTENT, 276, 12, palette.main.text, step = 150)
    Caption(stringResource(R.string.recap_thanks_note), 500, end + 16, palette.main.text)
    val tones = agentTones(agents)
    val places = when (agents.size) {
        0, 1 -> listOf(180 to 148)
        2 -> listOf(116 to 128, 246 to 104)
        else -> listOf(180 to 128, 62 to 92, 298 to 92)
    }
    val clock = LocalRecapClock.current
    places.forEachIndexed { index, (x, size) ->
        val at = 600 + index * 100
        RecapBot(
            tones.getOrElse(index) { palette.main }, x, 660 - size / 2, size,
            modifier = Modifier.graphicsLayer { translationY = (1f - RecapSpring.settle(clock.now - at)) * 420.dp.toPx() },
            profile = agents.getOrNull(index)?.profile ?: LocalRecapAgent.current,
        )
    }
}

private const val PODIUM_GAP = 8
private const val PODIUM_DEPTH = 300
private const val SHORT_WORD = 7
private const val MODEL_WORDS = 7
private const val TURN_STIFFNESS = 70f
private const val LETTER_BOT_TOP = 468
private const val LETTER_BOT_SIZE = 88
private const val LETTER_BOT_ROOM = 28
private const val SIGNATURE_CHARS = 40
