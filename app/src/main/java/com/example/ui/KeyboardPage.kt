package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.SavedSwitch
import com.example.dictionary.DictionaryCard
import com.example.ime.Browser
import com.example.ime.Clips
import com.example.ime.Key
import com.example.ime.KeyLook
import com.example.ime.KeyText
import com.example.ime.KeyboardSettings
import com.example.ime.KeyboardSettingsActivity
import com.example.ime.KeyboardSetup
import com.example.ime.KeyboardTheme
import com.example.ime.LetterColor
import com.example.ime.Macro
import com.example.ime.Macros
import com.example.ime.MicrophoneActivity
import com.example.ime.PasswordManager
import com.example.ime.SavedKeyboardSettings
import com.example.ime.Speller
import com.example.ui.theme.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** On the Tactical tab: how far the keyboard is, and the way to its page. */
@Composable
fun KeyboardCard() {
    val context = LocalContext.current
    val setup = remember { KeyboardSetup(context) }
    val state by setup.changes.collectAsStateWithLifecycle(remember { setup.now })
    val isInUse = state == KeyboardSetup.State.InUse

    ForgedCard {
        Heading("NINJA SEEK KEYBOARD")
        Gap(8.dp)
        Body("Your own keyboard, in every app. It fixes typos, writes with your AI crew, types what you say and keeps what you copy.")
        Gap(12.dp)
        when (state) {
            KeyboardSetup.State.Off -> Label("NOT TURNED ON YET", color = WarningOrange)
            KeyboardSetup.State.Allowed -> Label("ONE STEP TO GO", color = WarningOrange)
            KeyboardSetup.State.InUse -> Label("IN USE", color = SuccessGreen)
        }
        Gap(14.dp)
        ForgedButton(
            if (isInUse) "KEYBOARD SETTINGS" else "TURN IT ON",
            GreenPlateForge,
            { context.startActivity(KeyboardSettingsActivity.intent(context)) },
            Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Turns the keyboard on, and sets how it looks and types. The open keyboard follows every change at once.
 *
 * @param isForAi true puts what AI CORE needs on top
 */
@Composable
fun KeyboardPage(viewModel: CompanionViewModel, isForAi: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val setup = remember { KeyboardSetup(context) }
    val state by setup.changes.collectAsStateWithLifecycle(remember { setup.now })
    val saved = remember { SavedKeyboardSettings(context) }
    val settings by saved.changes.collectAsStateWithLifecycle(remember { saved.now })
    // Starts at the top again when the user comes for something else.
    val scroll = rememberSaveable(isForAi, saver = ScrollState.Saver) { ScrollState(0) }

    Column(Modifier.fillMaxSize().background(Night).carbon(0.8f)) {
        Wear(BAR_LOOK) { PageBar("NINJA SEEK KEYBOARD", onClose) }
        Wear(Look.Glass) {
            Box(Modifier.weight(1f)) {
                Art(R.drawable.pattern_leaf, AbsoluteAlignment.TopRight, 210.dp, Modifier.scale(1f, -1f), alpha = 0.22f)
                Art(R.drawable.pattern_waves_bottom, AbsoluteAlignment.CenterLeft, 190.dp, alpha = 0.20f, y = 40.dp)
                Art(R.drawable.pattern_leaf, AbsoluteAlignment.BottomLeft, 190.dp, Modifier.scale(-1f, 1f), alpha = 0.22f)
                // Ends above the keyboard.
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                    Column(
                        Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = Look.Glass.pageMargin, vertical = 24.dp),
                        Arrangement.spacedBy(24.dp),
                    ) {
                        if (isForAi) {
                            MultiBrainKeyCard(viewModel)
                            PathwaySettings()
                            AiCard()
                        }
                        KeyboardTip(state) { TurnOnCard(setup, state) }
                        LookCard(settings, saved::change)
                        StripCard(settings, saved::change)
                        StealthCard(settings, saved::change)
                        MessagesCard()
                        CommsCard(settings, saved::change)
                        QuickAnswersCard()
                        SpotterCard()
                        QuickAppsCard()
                        LettersCard(settings, saved::change)
                        FeelCard(settings, saved::change)
                        CypherLinesCard()
                        TypingCard(settings, saved::change)
                        DictionaryCard()
                        MacrosCard()
                        LoginsCard()
                        if (!isForAi) {
                            MultiBrainKeyCard(viewModel)
                            PathwaySettings()
                            AiCard()
                        }
                        MovesCard()
                        ResetCard { saved.change { KeyboardSettings() } }
                    }
                    if (state == KeyboardSetup.State.InUse) TryBox()
                }
            }
        }
    }
}

/** The title, with an arrow that leads back. */
@Composable
private fun PageBar(title: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Column {
            Box(Modifier.fillMaxWidth().background(Color(0xFF111417)).windowInsetsTopHeight(WindowInsets.statusBars))
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E2124))
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                    .height(58.dp),
            ) {
                IconButton(onClose, Modifier.align(Alignment.CenterStart).padding(start = 6.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Coral)
                }
                Text(
                    title,
                    // Keeps clear of the arrow and of the big star.
                    Modifier.align(Alignment.CenterStart).padding(start = 60.dp, end = 84.dp).shrinkToFit(),
                    color = Coral,
                    fontFamily = RobotoCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                    style = LocalTextStyle.current.copy(shadow = textGlow(LampRed.copy(alpha = 0.35f), 9.dp)),
                )
            }
        }
        Art(R.drawable.star_corner, AbsoluteAlignment.TopRight, 83.dp, Modifier.scale(-1f, 1f))
    }
}

// --- Turning it on ---

@Composable
private fun TurnOnCard(setup: KeyboardSetup, state: KeyboardSetup.State) {
    ForgedCard {
        if (state == KeyboardSetup.State.InUse) {
            Label("NINJA SEEK IS YOUR KEYBOARD", color = SuccessGreen)
            Gap(5.dp)
            Body("It opens in every app as soon as you tap a text field.")
            Gap(14.dp)
            ForgedButton("USE ANOTHER KEYBOARD", SmallSteelForge, setup::choose, Modifier.fillMaxWidth())
            return@ForgedCard
        }
        Heading("TURN IT ON")
        Gap(14.dp)
        Step("1. Allow it", "Flip the switch next to Ninja Seek in Android's list of keyboards.", isDone = state == KeyboardSetup.State.Allowed)
        if (state == KeyboardSetup.State.Off) {
            Gap(12.dp)
            ForgedButton("OPEN ANDROID'S LIST", GreenPlateForge, setup::openAndroidsList, Modifier.fillMaxWidth())
        }
        Gap(20.dp)
        Step("2. Choose it", "Pick Ninja Seek from the keyboards on this phone.", isDone = false)
        Gap(12.dp)
        ForgedButton("CHOOSE KEYBOARD", GreenPlateForge, setup::choose, Modifier.fillMaxWidth(), enabled = state == KeyboardSetup.State.Allowed)
        Gap(16.dp)
        Note(
            "Android warns you about every extra keyboard, because a keyboard sees what you type. Ninja Seek keeps it on " +
                "this phone. Text only leaves it when you tap AI CORE, PROOFREAD or, with Google's voice, READ ALOUD. It then goes to the AI that you have chosen.",
        )
    }
}

@Composable
private fun Step(name: String, about: String, isDone: Boolean) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(13.dp)) {
        TickBox(isDone)
        Column {
            Label(name)
            Gap(3.dp)
            Body(about)
        }
    }
}

/** Stays above the keyboard, so that every change on the page can be seen and tried at once. */
@Composable
private fun TryBox() {
    var text by rememberSaveable { mutableStateOf("") }
    ForgedTextField(
        text,
        { text = it },
        "Try the keyboard here",
        Modifier
            .drawBehind { drawLine(SteelEdge, center.copy(x = 0f, y = 0f), center.copy(x = size.width, y = 0f), 1.dp.toPx()) }
            .fillMaxWidth()
            .padding(horizontal = Look.Glass.pageMargin, vertical = 10.dp)
            .heightIn(max = 130.dp)
            .testTag("keyboard_try_box"),
    )
}

// --- Looks ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookCard(settings: KeyboardSettings, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) {
    // On a narrow phone with large text, the longest name does not fit under a third of the row.
    val themesInARow = if (LocalConfiguration.current.screenWidthDp < 270 * LocalDensity.current.fontScale) 2 else 3

    ForgedCard {
        Heading("THEME AND SIZE")
        Gap(16.dp)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(12.dp)) {
            for (row in KeyboardTheme.entries.chunked(themesInARow)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    for (theme in row) {
                        ThemeTile(settings.copy(theme = theme), settings.theme == theme, { change { it.copy(theme = theme) } }, Modifier.weight(1f))
                    }
                    repeat(themesInARow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Gap(20.dp)

        Label("Letters: ${settings.letterColor.label}")
        Gap(4.dp)
        FlowRow(Modifier.selectableGroup()) {
            for (color in LetterColor.entries) {
                Swatch(color, settings.theme, settings.letterColor == color) { change { it.copy(letterColor = color) } }
            }
        }
        if (settings.letterColor.color != null && settings.letters != settings.letterColor.color) {
            Gap(6.dp)
            Note("Nobody could read this color on this theme, so the letters keep the theme's own.", color = WarningOrange)
        }
        Gap(20.dp)

        Label("Height: ${settings.height}")
        SteelSlider(
            settings.height,
            KeyboardSettings.HEIGHTS,
            step = 10,
            { height -> change { it.copy(height = height) } },
            Modifier.semantics { contentDescription = "Height" }.testTag("slider_height"),
        )
        Gap(10.dp)
        Label(if (settings.bottomOffsetDp == 0) "Raised: not at all" else "Raised: ${settings.bottomOffsetDp}")
        SteelSlider(
            settings.bottomOffsetDp,
            KeyboardSettings.OFFSETS,
            step = 10,
            { offset -> change { it.copy(bottomOffsetDp = offset) } },
            Modifier.semantics { contentDescription = "Raised" }.testTag("slider_raised"),
        )
        Note("Lifts the keys to where your thumbs are. The last row always stays above Android's own bar.")
        Gap(10.dp)
        Label("Background: ${settings.solidity}% solid")
        SteelSlider(
            settings.solidity,
            KeyboardSettings.SOLIDITIES,
            step = 5,
            { solidity -> change { it.copy(solidity = solidity) } },
            Modifier.semantics { contentDescription = "Background" }.testTag("slider_background"),
        )
        Note("Below 100%, the app behind the keyboard shines through.")
        Gap(20.dp)

        Label("Taller in browsers")
        Gap(3.dp)
        Note("Bigger keys while you search.")
        Gap(6.dp)
        for (browser in Browser.entries) {
            val isTall = browser in settings.tallIn
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(isTall, role = Role.Checkbox) { change { it.copy(tallIn = if (isTall) it.tallIn - browser else it.tallIn + browser) } }
                    .padding(start = 4.dp),
                Arrangement.spacedBy(13.dp),
                Alignment.CenterVertically,
            ) {
                TickBox(isTall)
                Body(browser.name)
            }
        }
    }
}

/** A few keys of the theme, drawn the way the keyboard draws them. */
@Composable
private fun ThemeTile(settings: KeyboardSettings, isChosen: Boolean, onChoose: () -> Unit, modifier: Modifier) {
    val look = remember(settings) { KeyLook(settings, isHidden = false) }
    val shape = RoundedCornerShape(7.dp)
    Column(
        modifier.selectable(isChosen, role = Role.RadioButton, onClick = onChoose),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .border(if (isChosen) 2.dp else 1.dp, if (isChosen) Jade else SteelEdge, shape)
                .clip(shape)
                .then(look.frame(bar = 0, arm = 14.dp))
                .padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 10.dp)
                .clearAndSetSemantics {},
        ) {
            for (key in listOf(Key.Sign("N"), Key.Sign("S"), Key.Enter)) {
                Box(Modifier.weight(1f).fillMaxHeight().then(look.plate(key) { false }), Alignment.Center) {
                    if (key is Key.Sign) {
                        KeyText(key.text, 17.dp, look.ink(key), look, font = look.keyFont)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.KeyboardReturn, null, Modifier.size(15.dp), tint = look.ink(key))
                    }
                }
            }
        }
        Gap(5.dp)
        Note(settings.theme.label, color = if (isChosen) Jade else Mist, textAlign = TextAlign.Center)
    }
}

/** A letter color to choose. The theme's own one carries a letter, because another one may look just like it. */
@Composable
internal fun Swatch(color: LetterColor, theme: KeyboardTheme, isChosen: Boolean, name: String = "${color.label} letters", onChoose: () -> Unit) {
    val own = color.color
    Box(
        Modifier
            .size(48.dp)
            .drawBehind {
                // A glass button in a dark ring. The theme's own one is dark glass with a letter on it.
                val light = own ?: Color(0xFF3A4347)
                drawCircle(Color(0xFF0C1012), 17.dp.toPx())
                drawCircle(Color(0xFF59646A), 17.dp.toPx(), style = Stroke(1.2.dp.toPx()))
                drawCircle(Brush.radialGradient(0f to lerp(light, Color.White, 0.30f), 0.55f to light, 1f to lerp(light, Color.Black, 0.38f), center = center - Offset(0f, 4.dp.toPx()), radius = 17.dp.toPx()), 13.5.dp.toPx())
                flare(center - Offset(0f, 7.dp.toPx()), 8.dp.toPx(), 4.5.dp.toPx(), Color.White.copy(alpha = 0.45f))
                if (!isChosen) return@drawBehind
                val ring = own ?: Jade
                drawCircle(ring.copy(alpha = 0.25f), 21.dp.toPx(), style = Stroke(5.dp.toPx()))
                drawCircle(ring, 20.5.dp.toPx(), style = Stroke(2.2.dp.toPx()))
            }
            .selectable(isChosen, role = Role.RadioButton, onClick = onChoose)
            .semantics { contentDescription = name },
        Alignment.Center,
    ) {
        if (own == null) {
            Text("A", Modifier.clearAndSetSemantics {}, color = if (isChosen) Jade else Snow, fontFamily = Inconsolata, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

// --- Typing ---

@Composable
private fun TypingCard(settings: KeyboardSettings, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasSpellChecker = lookAgain { Speller.isAvailable(context) }

    ForgedCard {
        Heading("TYPING")
        Gap(14.dp)
        Setting("Capital letters", "The first letter of a sentence turns into a capital.", settings.autoCapitals) {
            change { it.copy(autoCapitals = !it.autoCapitals) }
        }
        Setting("Fix typos by itself", "Space repairs the word before it. Erase right after that to get your own word back.", settings.autoCorrect) {
            change { it.copy(autoCorrect = !it.autoCorrect) }
        }
        Setting("Better spellings", "Shows above the keys what a misspelled word could be.", settings.suggestions) {
            change { it.copy(suggestions = !it.suggestions) }
        }
        if (!hasSpellChecker) {
            Note(
                "This phone's spell checker is switched off, so Ninja Seek can't see typos. You can switch it on in Android's " +
                    "settings for language and keyboards.",
                color = WarningOrange,
            )
            Gap(14.dp)
        }
        Setting("Two spaces make a period", "Type two spaces after a word to end the sentence.", settings.doubleSpacePeriod) {
            change { it.copy(doubleSpacePeriod = !it.doubleSpacePeriod) }
        }
        Setting("Swipe left to erase", "One quick swipe over the keys erases the last five words. Undo brings them back.", settings.swipePurge) {
            change { it.copy(swipePurge = !it.swipePurge) }
        }
        Setting("Clipboard history", "Keeps the last 20 texts you copied, encrypted on this phone. Switching it off erases them.", settings.keepsClips) {
            if (settings.keepsClips) scope.launch { withContext(NonCancellable) { Clips(context).clear() } }
            change { it.copy(keepsClips = !it.keepsClips) }
        }
    }
}

/** One line in the list of switches. */
@Composable
internal fun Setting(name: String, about: String, isOn: Boolean, onToggle: () -> Unit) {
    CardDivider()
    SwitchRow(name, about, isOn, onToggle, Modifier.padding(vertical = 14.dp))
}

// --- Macros ---

@Composable
private fun MacrosCard() {
    val context = LocalContext.current
    val saved = remember { Macros(context) }
    var macros by remember { mutableStateOf<List<Macro>?>(null) }
    val edits = remember { Channel<List<Macro>>(Channel.CONFLATED) }
    var isSaved by remember { mutableStateOf(true) }

    // After the start, only Code Red changes them from outside.
    LaunchedEffect(Unit) { saved.saved.collect { if (macros == null || it == null) macros = it ?: Macros.FIRST } }
    // Goes on after the page has closed, until the last edit is saved.
    LaunchedEffect(Unit) { withContext(NonCancellable) { for (edit in edits) isSaved = saved.save(edit) } }
    DisposableEffect(Unit) { onDispose { edits.close() } }

    ForgedCard {
        Heading("MACROS")
        Gap(8.dp)
        Body("Hold a letter to type a longer text: your address, your number, a line you need all the time. They are on the symbols page too.")
        Gap(6.dp)
        val shown = macros ?: return@ForgedCard
        shown.forEachIndexed { i, macro ->
            fun change(new: Macro) {
                val edited = shown.toMutableList().apply { set(i, new) }
                macros = edited
                edits.trySend(edited)
            }
            Gap(8.dp)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                ForgedTextField(macro.letter, { change(macro.copy(letter = newLetter(macro.letter, it))) }, "Key", Modifier.width(76.dp).testTag("macro_key_$i"))
                ForgedTextField(macro.text, { change(macro.copy(text = it)) }, "Types", Modifier.weight(1f).testTag("macro_text_$i"))
            }
        }
        val letters = shown.map { it.letter }.filter { it.isNotEmpty() }
        if (letters.distinct().size < letters.size) {
            Gap(10.dp)
            Note("Two macros hang on the same letter. Only the first one works.", color = WarningOrange)
        }
        if (!isSaved) {
            Gap(10.dp)
            Note("This phone could not save your macros.", color = WarningOrange)
        }
        Gap(12.dp)
        Note("Encrypted on this phone, and hidden while it is locked.")
    }
}

/** A macro hangs on one letter of the keyboard. The one that was just typed takes the place of the [old] one. */
private fun newLetter(old: String, typed: String): String {
    val letters = typed.map { it.lowercase() }.filter { it in "a".."z" && it.length == 1 }
    return letters.lastOrNull { it != old } ?: letters.firstOrNull().orEmpty()
}

// --- Logins from a password manager ---

@Composable
private fun LoginsCard() {
    val context = LocalContext.current
    val manager = remember { PasswordManager(context) }
    val name = lookAgain(manager::name)
    val canChooseProtonPass = lookAgain(manager::canChooseProtonPass)

    ForgedCard {
        Heading("LOGINS ABOVE THE KEYS")
        Gap(8.dp)
        Body("Tap a login field, and your password manager offers its logins right above the keys. One tap fills them in, and nothing goes through the clipboard.")
        Gap(12.dp)
        when {
            !manager.worksWithKeyboard -> Label("NEEDS ANDROID 11", color = WarningOrange)
            name == null -> Label("NO PASSWORD MANAGER CHOSEN", color = WarningOrange)
            else -> Label("LOGINS COME FROM ${name.uppercase()}", color = SuccessGreen)
        }
        if (manager.worksWithKeyboard && canChooseProtonPass) {
            Gap(14.dp)
            ForgedButton("USE PROTON PASS", GreenGlassForge, manager::chooseProtonPass, Modifier.fillMaxWidth())
        }
        Gap(12.dp)
        Note(
            "Works with Proton Pass and every other password manager that fills in logins on Android. It decides what it offers. Some " +
                "browsers have to allow it first: look for \"autofill\" in their settings.",
        )
    }
}

// --- AI CORE and voice ---

@Composable
private fun AiCard() {
    val context = LocalContext.current
    val offlineMode = remember { SavedSwitch.offlineMode(context) }
    val isOffline by offlineMode.changes.collectAsStateWithLifecycle(offlineMode.isOn)
    val mayListen = lookAgain {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    ForgedCard {
        Heading("AI CORE AND VOICE")
        Gap(14.dp)
        Setting(
            "Offline mode",
            if (isOffline) {
                "Nothing goes to the cloud while this is on. AI CORE then needs an AI on the phone itself: pathway C."
            } else {
                "AI CORE asks the cloud when you tap one of its buttons. With pathway C on, it asks the phone itself."
            },
            isOffline,
        ) { offlineMode.isOn = !isOffline }
        CardDivider()
        Gap(14.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Microphone")
                Gap(3.dp)
                Note("Only listens after you tap it on the keyboard. Your phone's own speech service writes down what you say.")
            }
            if (mayListen) Badge("ALLOWED", SuccessGreen)
        }
        if (!mayListen) {
            Gap(14.dp)
            ForgedButton(
                "ALLOW MICROPHONE",
                GreenGlassForge,
                { context.startActivity(Intent(context, MicrophoneActivity::class.java)) },
                Modifier.fillMaxWidth(),
            )
        }
    }
}

// --- The rest ---

@Composable
private fun MovesCard() {
    ForgedCard {
        Heading("SECRET MOVES")
        for ((move, effect) in MOVES) {
            Gap(14.dp)
            Label(move)
            Gap(3.dp)
            Note(effect)
        }
    }
}

private val MOVES = listOf(
    "The eye in the frame" to "Hold it to look through the keyboard at the page behind it. Tap it twice, and it stays like that while you type.",
    "Hold 1" to "Hides the keyboard from curious eyes. The keys still work. Hold 2 to see them again.",
    "Hold the space bar" to "After two and a half seconds the whole text is gone for good. Let go early to keep it.",
    "Slide before you let go" to "Landed on the wrong key? Slide to the right one.",
    "Tap shift twice" to "Capitals stay on until you tap it again.",
    "Hold the erase key" to "Erases letter by letter, then word by word.",
)

@Composable
private fun ResetCard(onReset: () -> Unit) {
    ForgedCard {
        Body("Start over with the looks and the switches. Your macros, your copied texts and your key stay.")
        Gap(14.dp)
        ForgedButton("RESET KEYBOARD", RedGlassForge, onReset, Modifier.fillMaxWidth())
    }
}

/** For what only Android's own windows can change. Looks at it again each time the user comes back from there. */
@Composable
internal fun <T> lookAgain(look: () -> T): T {
    var seen by remember { mutableStateOf(look()) }
    LifecycleResumeEffect(Unit) {
        seen = look()
        onPauseOrDispose {}
    }
    return seen
}
