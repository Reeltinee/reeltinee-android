package io.github.reeltinee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.AvatarPalette
import io.github.reeltinee.app.AvatarPresets
import io.github.reeltinee.app.HouseholdLock
import io.github.reeltinee.app.KidsLock
import io.github.reeltinee.app.Unlock
import io.github.reeltinee.app.PeopleStep
import io.github.reeltinee.app.R
import io.github.reeltinee.app.Person
import io.github.reeltinee.app.PinOutcome
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.DeviceWord
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.tap
import kotlinx.coroutines.launch


/** "Wrong PIN." and the keypad's other errors: a light red that reads on both themes. */
internal val ErrorText = Color(0xFFF49A85)


/** A person's colored circle with their initial, or a household profile's avatar preset (the shared art). */
@Composable
fun Avatar(person: Person, size: Dp, modifier: Modifier = Modifier) {
    val preset = AvatarPresets.presetFor(person)?.let(::avatarDrawable)
    Box(
        modifier.size(size).clip(CircleShape).background(Color(AvatarPalette.colorFor(person))),
        contentAlignment = Alignment.Center,
    ) {
        if (preset != null) {
            // The art is drawn on the color, filling the circle (avatars.json).
            Image(painterResource(preset), contentDescription = null, modifier = Modifier.fillMaxSize().testTag("avatar.${person.avatar}"))
        } else {
            Text(
                person.initial,
                color = Color(AvatarPalette.textFor(person)),
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.44f).sp,
            )
        }
    }
}

/** A preset's drawable (tools/avatars-from-web.py). */
private fun avatarDrawable(id: String): Int? = when (id) {
    "fox" -> R.drawable.avatar_fox
    "owl" -> R.drawable.avatar_owl
    "bear" -> R.drawable.avatar_bear
    "cat" -> R.drawable.avatar_cat
    "dog" -> R.drawable.avatar_dog
    "panda" -> R.drawable.avatar_panda
    "rabbit" -> R.drawable.avatar_rabbit
    "penguin" -> R.drawable.avatar_penguin
    "lion" -> R.drawable.avatar_lion
    "frog" -> R.drawable.avatar_frog
    "whale" -> R.drawable.avatar_whale
    "robot" -> R.drawable.avatar_robot
    else -> null
}

/** "person" today, "profile" with household profiles. */
private fun Session.who(): String = if (household) "profile" else "person"

/** "Add person": a dashed circle with a plus. */
@Composable
private fun AddCircle(size: Dp, color: Color) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 2.dp.toPx().coerceAtLeast(size.toPx() / 40f)
            drawCircle(color, radius = this.size.minDimension / 2 - w, style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 4, w * 3))))
        }
        Icon(Icons.Outlined.Add, contentDescription = null, tint = color, modifier = Modifier.size(size * 0.45f))
    }
}

/** A small label in a pill: "Kids", "PIN", "Kids · no PIN". */
@Composable
private fun Chip(text: String, color: Color) {
    Box(Modifier.border(BorderStroke(1.dp, color), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelMedium)
    }
}

/** Focus that lands here once it's on screen (the remote; a phone shows none until touched). */
@Composable
private fun InitialFocus(focus: FocusRequester, key: Any? = Unit) {
    val phone = LocalPhone.current
    val input = androidx.compose.ui.platform.LocalInputModeManager.current
    LaunchedEffect(key) {
        if (phone) return@LaunchedEffect
        // A new dialog has its own window and may still be in touch mode.
        input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
        repeat(6) {
            withFrameNanos { }
            if (focus.requestFocus()) return@LaunchedEffect
        }
    }
}

/**
 * The top bar's who's watching: the person's circle and first name, on its own at the right
 * between Search and Settings. OK opens Switch person.
 */
@Composable
fun SwitchPersonButton(session: Session, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    val person = session.current ?: return
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(if (focused) brand.focus else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { session.openPanel() }
            .semantics(mergeDescendants = true) { contentDescription = "Switch ${session.who()}, ${person.shownName} watching" }
            .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(person, 28.dp)
        Spacer(Modifier.width(8.dp))
        Text(firstName(person.shownName), style = MaterialTheme.typography.labelLarge, color = if (focused) brand.background else brand.text, maxLines = 1)
    }
}

/** A phone's header: the person watching's circle, a tap opens the panel. */
@Composable
fun PhonePersonButton(session: Session) {
    val person = session.current ?: return
    Box(Modifier.size(44.dp).clickable(role = Role.Button) { session.openPanel() }.padding(6.dp).testTag("phone.person").semantics { contentDescription = "Switch ${session.who()}, ${person.shownName} watching" }) {
        Avatar(person, 32.dp)
    }
}

/** A screen of the people flow that covers the app and keeps the remote to itself. */
@Composable
private fun FullScreen(onBack: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(brand.background).then(if (phone) Modifier.systemBarsPadding() else Modifier)) { content() }
    }
}

/** Whatever step of the people flow is open: the panel, a PIN, adding a person. */
@Composable
fun PeopleSteps(session: Session) {
    when (val step = session.step) {
        null -> {}
        PeopleStep.Panel -> SwitchPanel(session)
        is PeopleStep.Pin -> androidx.compose.runtime.key(step) { SwitchPin(session, step) }
        PeopleStep.Add -> AddPersonScreen(session)
        is PeopleStep.Gate -> androidx.compose.runtime.key(step) { GrownUpGate(session, step) }
        is PeopleStep.GatePin -> androidx.compose.runtime.key(step) { GatePinPad(session, step) }
        is PeopleStep.GateSetPin -> androidx.compose.runtime.key(step) { GateSetPin(session, step) }
        is PeopleStep.GrownUpPin -> androidx.compose.runtime.key(step) { GrownUpPinPad(session, step) }
    }
    session.notice?.let { text ->
        ChoiceDialog("Couldn't switch", onDismiss = { session.notice = null }) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalBrand.current.textMuted, modifier = Modifier.testTag("notice"))
            ChoiceButton("OK", focus = remember { FocusRequester() }) { session.notice = null }
        }
    }
}

/**
 * With household profiles: any grown-up's PIN on one keypad, checked by the server (the
 * switch itself, or `POST /profiles/grown-up-pin/verify`), opens what the kids lock kept shut.
 */
@Composable
private fun GrownUpPinPad(session: Session, step: PeopleStep.GrownUpPin) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val shown = (step.why as? Unlock.Switch)?.person ?: session.current ?: return
    Box(Modifier.testTag("grownUpPin")) {
        PinPad(
            shown, "A grown-up's PIN to ${step.why.purpose()}", message, busy, attempt,
            onPin = { pin ->
                busy = true
                scope.launch {
                    val outcome = session.enterGrownUpPin(step, pin)
                    message = outcome.message
                    busy = false
                    attempt++
                }
            },
            onBack = { session.closeStep() },
        )
    }
}

/** What the kids lock's screen says it's opening. */
private fun Unlock.purpose(): String = when (this) {
    Unlock.Settings -> "open Settings"
    Unlock.Add -> "add a person"
    is Unlock.Switch -> "switch to ${person.shownName}"
    Unlock.SignOut -> "sign out"
    is Unlock.ChangeServer -> "sign out and change servers"
}

/**
 * The kids lock (KidsLock): a grown-up on this TV picks themself, then types their own PIN.
 * With no grown-up PIN on the TV yet, the one picked chooses one first.
 */
@Composable
private fun GrownUpGate(session: Session, step: PeopleStep.Gate) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val grownUps = KidsLock.grownUps(session.people)
    val setup = session.needsGrownUpPin
    var busy by remember { mutableStateOf(false) }
    FullScreen(onBack = { session.closeStep() }) {
        Column(
            Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 20.dp else 48.dp, vertical = 27.dp).testTag("gate"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = brand.focus, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                if (setup) "A grown-up needs a PIN" else "Ask a grown-up",
                style = MaterialTheme.typography.displaySmall, color = brand.text, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (setup) "To ${step.why.purpose()} from a Kids profile, a grown-up on this $DeviceWord types their PIN. Nobody here has one yet: a grown-up picks themself and chooses one."
                else "To ${step.why.purpose()} from a Kids profile, a grown-up picks themself and types their PIN.",
                style = MaterialTheme.typography.titleMedium, color = brand.textMuted, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 640.dp),
            )
            Spacer(Modifier.height(36.dp))
            val size = if (phone) 72.dp else 104.dp
            // Only grown-ups who can open it: with PINs set, those with one; before that, any grown-up.
            val choices = if (setup) grownUps else grownUps.filter { it.pinSet }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(if (phone) 20.dp else 36.dp)) {
                choices.forEachIndexed { i, person ->
                    PickerItem(
                        onClick = {
                            if (!busy) {
                                busy = true
                                scope.launch {
                                    try { session.gateBy(step, person.key) } finally { busy = false }
                                }
                            }
                        },
                        modifier = (if (i == 0) Modifier.focusRequester(focus) else Modifier).testTag("gate.${person.shownName}"),
                        circle = { Avatar(person, size) },
                        name = person.shownName,
                        label = if (setup) "No PIN" else "PIN",
                        locked = !setup,
                        size = size,
                    )
                }
            }
        }
        InitialFocus(focus)
    }
}

/** The grown-up's own PIN on the kids lock. */
@Composable
private fun GatePinPad(session: Session, step: PeopleStep.GatePin) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    PinPad(
        step.person, "${step.person.shownName}'s PIN to ${step.why.purpose()}", message, busy, attempt,
        onPin = { pin ->
            busy = true
            scope.launch {
                val outcome = session.enterGatePin(step, pin)
                message = outcome.message
                busy = false
                attempt++
            }
        },
        onBack = { session.closeStep() },
    )
}

/** No grown-up on this TV has a PIN: the one who picked themself chooses theirs, twice. */
@Composable
private fun GateSetPin(session: Session, step: PeopleStep.GateSetPin) {
    val scope = rememberCoroutineScope()
    var fresh by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val title = if (fresh == null) "${step.person.shownName}, choose a PIN" else "Enter the new PIN again"
    PinPad(
        step.person, title, message, busy, attempt,
        onPin = { pin ->
            val first = fresh
            when {
                first == null -> { fresh = pin; message = null; attempt++ }
                first != pin -> { fresh = null; message = "The PINs didn't match. Choose a PIN."; attempt++ }
                else -> {
                    busy = true
                    scope.launch {
                        val outcome = session.setGatePin(step, pin)
                        if (outcome != PinOutcome.Ok) {
                            fresh = null
                            message = outcome.message
                        }
                        busy = false
                        attempt++
                    }
                }
            }
        },
        onBack = { session.closeStep() },
    )
}

/** The side panel: the people on this TV, then Add person. Focus starts on the person watching. */
@Composable
private fun SwitchPanel(session: Session) {
    val brand = LocalBrand.current
    val scope = rememberCoroutineScope()
    val phone = LocalPhone.current
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = { session.closeStep() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize()) {
            // Tapping beside the panel closes it.
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tap { session.closeStep() })
            Column(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(if (phone) 340.dp else 360.dp).background(brand.background)
                    .then(if (phone) Modifier.systemBarsPadding() else Modifier)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Switch ${session.who()}", style = MaterialTheme.typography.headlineSmall, color = brand.text, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
                session.people.forEach { person ->
                    val isCurrent = person.key == session.current?.key
                    PanelRow(
                        onClick = { scope.launch { session.choose(person.key) } },
                        modifier = if (isCurrent) Modifier.focusRequester(first) else Modifier,
                        leading = { Avatar(person, 44.dp) },
                        label = person.shownName,
                        trailing = { focused ->
                            val color = if (focused) brand.background else brand.textMuted
                            when {
                                isCurrent -> Text("Watching now", style = MaterialTheme.typography.labelMedium, color = color)
                                person.kids -> Chip("Kids", color)
                                person.pinSet -> Icon(Icons.Outlined.Lock, contentDescription = "PIN", tint = color, modifier = Modifier.size(20.dp))
                            }
                        },
                    )
                }
                // A kids-grant TV sees only kids profiles: grown-ups add profiles elsewhere.
                if (!(session.household && session.grant == HouseholdLock.KIDS_GRANT)) {
                    PanelRow(
                        onClick = { session.addPerson() },
                        leading = { focused -> AddCircle(44.dp, if (focused) brand.background else brand.text) },
                        label = "Add ${session.who()}",
                    )
                }
            }
        }
        InitialFocus(first)
    }
}

@Composable
private fun PanelRow(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leading: @Composable (Boolean) -> Unit,
    trailing: @Composable (Boolean) -> Unit = {},
) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (focused) brand.focus else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading(focused)
        Spacer(Modifier.width(14.dp))
        Text(
            label, style = MaterialTheme.typography.titleMedium, color = if (focused) brand.background else brand.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        trailing(focused)
    }
}

/**
 * "Who's watching?": a row of big circles, the person last watching focused. It stands in
 * front of Home at launch when the setting asks, or when that person has a PIN.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun WhoIsWatching(session: Session) {
    val brand = LocalBrand.current
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val phone = LocalPhone.current
    val focus = remember { FocusRequester() }
    // Back leaves the app, as on Home: nobody is let in without choosing.
    BackHandler { activity?.moveTaskToBack(true) }
    Column(
        Modifier.fillMaxSize().background(brand.background).then(if (phone) Modifier.systemBarsPadding() else Modifier).verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 20.dp else 48.dp, vertical = 27.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Who's watching?", style = MaterialTheme.typography.displaySmall, color = brand.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(48.dp))
        // Five circles and more (a household's profiles and Add) fit the TV's width a size smaller.
        val size = if (phone) 88.dp else if (session.people.size >= 4) 104.dp else 128.dp
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 40.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            session.people.forEach { person ->
                PickerItem(
                    onClick = { scope.launch { session.choose(person.key) } },
                    modifier = if (person.key == session.picker) Modifier.focusRequester(focus) else Modifier,
                    circle = { Avatar(person, size) },
                    name = person.shownName,
                    label = when {
                        person.kids -> "Kids"
                        person.pinSet -> "PIN"
                        else -> null
                    },
                    locked = person.pinSet && !person.kids,
                    size = size,
                )
            }
            if (!(session.household && session.grant == HouseholdLock.KIDS_GRANT)) {
                PickerItem(
                    onClick = { session.addPerson() },
                    circle = { AddCircle(size, brand.text) },
                    name = "Add ${session.who()}",
                    label = null,
                    locked = false,
                    size = size,
                )
            }
        }
        if (session.needsGrownUpPin) {
            Spacer(Modifier.height(36.dp))
            Text(
                "Kids profiles here lock with a grown-up's PIN, and no grown-up on this $DeviceWord has one yet. A grown-up can set one in Settings › People.",
                style = MaterialTheme.typography.titleMedium, color = brand.textMuted, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 720.dp).testTag("picker.needsPin"),
            )
        }
    }
    InitialFocus(focus, session.picker)
}

@Composable
private fun PickerItem(
    onClick: () -> Unit,
    circle: @Composable () -> Unit,
    name: String,
    label: String?,
    locked: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier.widthIn(min = size + 16.dp).onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.border(BorderStroke(5.dp, if (focused) brand.focus else Color.Transparent), CircleShape).padding(9.dp)) { circle() }
        Spacer(Modifier.height(12.dp))
        Text(name, style = MaterialTheme.typography.titleLarge, color = if (focused) brand.focus else brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        // The same height with or without a label, so the names line up.
        Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (label != null) {
                if (locked) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = brand.textMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(label, style = MaterialTheme.typography.labelMedium, color = brand.textMuted)
            }
        }
    }
}

/**
 * The PIN keypad: the person's circle and [title], four dots, then 1 to 9, an empty cell, 0
 * and Delete. No Back key on screen: the remote's Back cancels. The remote's number keys type
 * too. Four digits send [onPin]; a new [attempt] clears them.
 */
@Composable
fun PinPad(person: Person, title: String, message: String?, busy: Boolean, attempt: Int, onPin: (String) -> Unit, onBack: () -> Unit) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    var digits by remember(attempt) { mutableStateOf("") }
    val first = remember { FocusRequester() }
    fun type(d: Char) {
        if (busy || digits.length >= 4) return
        digits += d
        if (digits.length == 4) onPin(digits)
    }
    fun delete() {
        if (!busy) digits = digits.dropLast(1)
    }
    FullScreen(onBack) {
        Column(
            Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 20.dp else 48.dp, vertical = 27.dp)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val d = digitOf(e.key)
                    when {
                        d != null -> { type(d); true }
                        e.key == Key.Backspace || e.key == Key.Delete -> { delete(); true }
                        else -> false
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(person, if (phone) 64.dp else 80.dp)
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = brand.text, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.semantics { contentDescription = "${digits.length} of 4 digits" },
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                repeat(4) { i ->
                    Box(
                        Modifier.size(16.dp).clip(CircleShape)
                            .background(if (i < digits.length) brand.text else Color.Transparent)
                            .border(BorderStroke(2.dp, brand.text), CircleShape),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(message ?: "", style = MaterialTheme.typography.bodyLarge, color = ErrorText, textAlign = TextAlign.Center, modifier = Modifier.height(26.dp))
            Spacer(Modifier.height(12.dp))
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "Delete")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                keys.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { k ->
                            when (k) {
                                "" -> Spacer(Modifier.size(width = 96.dp, height = 60.dp))
                                "Delete" -> PadKey(k, onClick = { delete() })
                                else -> PadKey(k, modifier = if (k == "1") Modifier.focusRequester(first) else Modifier, onClick = { type(k[0]) })
                            }
                        }
                    }
                }
            }
        }
        InitialFocus(first)
    }
}

private fun digitOf(key: Key): Char? = when (key) {
    Key.Zero, Key.NumPad0 -> '0'
    Key.One, Key.NumPad1 -> '1'
    Key.Two, Key.NumPad2 -> '2'
    Key.Three, Key.NumPad3 -> '3'
    Key.Four, Key.NumPad4 -> '4'
    Key.Five, Key.NumPad5 -> '5'
    Key.Six, Key.NumPad6 -> '6'
    Key.Seven, Key.NumPad7 -> '7'
    Key.Eight, Key.NumPad8 -> '8'
    Key.Nine, Key.NumPad9 -> '9'
    else -> null
}

@Composable
private fun PadKey(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.testTag("pin.$label").size(width = 96.dp, height = 60.dp).clip(RoundedCornerShape(14.dp))
            .background(if (focused) brand.focus else brand.surface)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = if (label.length == 1) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            color = if (focused) brand.background else brand.text,
        )
    }
}

/** A PIN before switching to its person. */
@Composable
private fun SwitchPin(session: Session, step: PeopleStep.Pin) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    PinPad(
        step.person, "${step.person.shownName}'s PIN", message, busy, attempt,
        onPin = { pin ->
            busy = true
            scope.launch {
                val outcome = session.enterPin(step, pin)
                message = outcome.message
                busy = false
                attempt++
            }
        },
        onBack = { session.closeStep() },
    )
}

/**
 * Adding a person: the same pairing as sign-in, approved on their own phone or computer,
 * signed in as themselves. Back ends the code.
 */
@Composable
private fun AddPersonScreen(session: Session) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    if (session.household) {
        AddProfileScreen(session)
        return
    }
    val state = rememberPairing(session) { pairing, me -> session.paired(pairing, me) }
    FullScreen(onBack = { session.closeStep() }) {
        Column(
            // The TV's safe area: nothing within 48 dp of the sides or 27 dp of the top and bottom.
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 24.dp else 48.dp, vertical = 27.dp),
        ) {
            Text("Add a person to this device", style = MaterialTheme.typography.displaySmall, color = brand.text)
            Spacer(Modifier.height(24.dp))
            val steps: @Composable () -> Unit = {
                Text(
                    "On their phone or computer, signed in as themselves: open ${session.server.removePrefix("https://")}/pair and type the code, or scan it with their phone's camera.",
                    style = MaterialTheme.typography.titleLarge, color = brand.text,
                )
            }
            val code: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val p = state.pair
                    val error = state.error
                    when {
                        error != null -> {
                            Text(error, style = MaterialTheme.typography.titleMedium, color = ErrorText, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = { state.retry() }, modifier = Modifier.tap { state.retry() }) { Text("Try again") }
                        }
                        p == null -> Text("Getting a code…", style = MaterialTheme.typography.titleMedium, color = brand.textMuted)
                        else -> {
                            PairCode(session, p, if (phone) 180.dp else 220.dp)
                            Spacer(Modifier.height(20.dp))
                            Text(p.code, style = MaterialTheme.typography.displayMedium.copy(letterSpacing = 6.sp), color = brand.text)
                        }
                    }
                }
            }
            if (phone) {
                steps()
                Spacer(Modifier.height(24.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { code() }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { steps() }
                    Spacer(Modifier.width(56.dp))
                    code()
                }
            }
            Spacer(Modifier.height(24.dp))
            val minutes = ((state.pair?.expiresIn ?: 600) + 59) / 60
            Text("Code works for $minutes ${if (minutes == 1) "minute" else "minutes"}", style = MaterialTheme.typography.bodyLarge, color = brand.textMuted)
        }
    }
}

/**
 * With household profiles, a profile is added where typing is easy: the web app's profiles,
 * signed in as a grown-up. This TV lists it at once, nobody pairs again.
 */
@Composable
private fun AddProfileScreen(session: Session) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val focus = remember { FocusRequester() }
    FullScreen(onBack = { session.closeStep() }) {
        Column(
            Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 24.dp else 48.dp, vertical = 27.dp)
                .widthIn(max = 760.dp).testTag("addProfile"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Add a profile", style = MaterialTheme.typography.displaySmall, color = brand.text, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Text(
                "On a phone or computer, open ${session.server.removePrefix("https://")} signed in as a grown-up of your household, and add the profile in your account's profiles. It shows up on this $DeviceWord by itself.",
                style = MaterialTheme.typography.titleLarge, color = brand.text, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            Button(onClick = { session.closeStep() }, modifier = Modifier.focusRequester(focus).tap { session.closeStep() }) { Text("OK") }
        }
        InitialFocus(focus)
    }
}

/**
 * Settings › People on this TV: a row per person, with the PIN buttons on the person
 * watching's row and Remove from this device on every row, then the "ask who's watching" switch.
 * Down from any button lands on the next row.
 */
@Composable
fun PeopleSettings(session: Session, askRow: @Composable (FocusRequester) -> Unit) {
    val brand = LocalBrand.current
    val scope = rememberCoroutineScope()
    val people = session.people
    val rowFocus = remember(people.size) { List(people.size) { FocusRequester() } }
    val askFocus = remember { FocusRequester() }
    var removing by remember { mutableStateOf<Person?>(null) }
    var pinChange by remember { mutableStateOf<PinChange?>(null) }
    var keepPin by remember { mutableStateOf(false) }
    val buttonColors = ButtonDefaults.colors(
        containerColor = brand.surface.copy(alpha = 0.85f), contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
    )
    var repairing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // The server has household profiles and this TV still holds one sign-in per person: pair once more.
        if (session.profilesOn && !session.household) {
            Text(
                "Your server has household profiles now. Pair this $DeviceWord once more to switch between your household's profiles here.",
                style = MaterialTheme.typography.bodyLarge, color = brand.text, modifier = Modifier.testTag("people.repairHint"),
            )
            Button(onClick = { repairing = true }, colors = buttonColors, modifier = Modifier.tap { repairing = true }.testTag("people.repair")) {
                Text("Pair again for profiles")
            }
        }
        people.forEachIndexed { i, person ->
            val isCurrent = person.key == session.current?.key
            val down = if (session.household) askFocus else rowFocus.getOrNull(i + 1) ?: askFocus
            val nav = Modifier.focusProperties { this.down = down }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(person, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        person.shownName + if (isCurrent) " (you)" else "",
                        style = MaterialTheme.typography.titleMedium, color = brand.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(10.dp))
                    when {
                        person.kids -> Chip("Kids · no PIN", brand.textMuted)
                        person.pinSet -> Chip("PIN", brand.textMuted)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    var first = true
                    fun Modifier.lead(): Modifier = (if (first) focusRequester(rowFocus[i]) else this).then(nav).also { first = false }
                    if (isCurrent && !person.kids) {
                        val mode = if (person.pinSet) PinChange.Change else PinChange.Set
                        Button(onClick = { pinChange = mode }, colors = buttonColors, modifier = Modifier.lead().tap { pinChange = mode }) {
                            Text(if (person.pinSet) "Change PIN" else "Set PIN")
                        }
                        if (person.pinSet) {
                            // The last grown-up PIN can't go while this TV has a Kids profile: it's what opens the kids lock.
                            val off = { if (KidsLock.lastPin(people, person)) keepPin = true else pinChange = PinChange.Off }
                            Button(onClick = off, colors = buttonColors, modifier = Modifier.lead().tap(off)) {
                                Text("Turn off PIN")
                            }
                        }
                    }
                    // With profiles the TV holds one household sign-in: nobody is removed from it on their own.
                    if (!session.household) {
                        Button(onClick = { removing = person }, colors = buttonColors, modifier = Modifier.lead().tap { removing = person }) {
                            Text("Remove from this device")
                        }
                    }
                }
            }
        }
        askRow(askFocus)
    }
    removing?.let { person ->
        val cancel = remember { FocusRequester() }
        ChoiceDialog("Remove ${person.shownName} from this device?", onDismiss = { removing = null }) {
            Text(
                "Their sign-in on this device ends. They can sign in again at any time.",
                style = MaterialTheme.typography.bodyMedium, color = brand.textMuted,
            )
            ChoiceButton("Remove") {
                removing = null
                scope.launch { session.remove(person.key) }
            }
            ChoiceButton("Cancel", focus = cancel) { removing = null }
        }
    }
    if (repairing) {
        ChoiceDialog("Pair again for profiles?", onDismiss = { repairing = false }) {
            Text(
                "Everyone here is signed out. Then a grown-up approves the new code for the whole household, or for kids only.",
                style = MaterialTheme.typography.bodyMedium, color = brand.textMuted,
            )
            ChoiceButton("Pair again") {
                repairing = false
                scope.launch { session.pairForHousehold() }
            }
            ChoiceButton("Cancel", focus = remember { FocusRequester() }) { repairing = false }
        }
    }
    if (keepPin) {
        ChoiceDialog("Keep your PIN", onDismiss = { keepPin = false }) {
            Text(
                "This $DeviceWord has a Kids profile, and yours is the only grown-up PIN here: it's what a kid needs a grown-up for. Remove the Kids profile, or have another grown-up set a PIN first.",
                style = MaterialTheme.typography.bodyMedium, color = brand.textMuted,
            )
            ChoiceButton("OK", focus = remember { FocusRequester() }) { keepPin = false }
        }
    }
    pinChange?.let { mode ->
        session.current?.let { person -> PinChangeScreen(session, person, mode) { pinChange = null } }
    }
}

enum class PinChange { Set, Change, Off }

/**
 * Setting, changing or turning off the PIN of the person watching: the current PIN first
 * when there is one, then the new one twice.
 */
@Composable
private fun PinChangeScreen(session: Session, person: Person, mode: PinChange, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(if (person.pinSet) Stage.Current else Stage.New) }
    var current by remember { mutableStateOf<String?>(null) }
    var fresh by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val title = when (stage) {
        Stage.Current -> "${person.shownName}'s current PIN"
        Stage.New -> "Choose a new PIN"
        Stage.Confirm -> "Enter the new PIN again"
    }
    fun next(s: Stage, error: String? = null) {
        stage = s
        message = error
        attempt++
    }
    suspend fun save(pin: String?) {
        val outcome = session.changePin(pin, current)
        when (outcome) {
            PinOutcome.Ok -> onDone()
            PinOutcome.Wrong -> next(Stage.Current, outcome.message)
            else -> next(if (pin == null) Stage.Current else Stage.New, outcome.message)
        }
    }
    PinPad(person, title, message, busy, attempt, onPin = { pin ->
        busy = true
        scope.launch {
            when (stage) {
                Stage.Current -> {
                    val outcome = session.checkPin(pin)
                    if (outcome == PinOutcome.Ok) {
                        current = pin
                        if (mode == PinChange.Off) save(null) else next(Stage.New)
                    } else {
                        next(Stage.Current, outcome.message)
                    }
                }
                Stage.New -> {
                    fresh = pin
                    next(Stage.Confirm)
                }
                Stage.Confirm -> if (pin != fresh) next(Stage.New, "The PINs didn't match. Choose a new PIN.") else save(pin)
            }
            busy = false
        }
    }, onBack = onDone)
}

private enum class Stage { Current, New, Confirm }

/** A person's first name, for the top bar ("Alex" of "Alex Morgan"). */
internal fun firstName(name: String): String = name.trim().split(Regex("\\s+")).firstOrNull()?.ifBlank { null } ?: name
