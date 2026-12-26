package cz.zashmg.guitartuner.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import cz.zashmg.guitartuner.Instrument
import cz.zashmg.guitartuner.InstrumentString
import cz.zashmg.guitartuner.R
import cz.zashmg.guitartuner.TunerState
import cz.zashmg.guitartuner.TunerViewModel
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TunerApp(viewModel: TunerViewModel = viewModel()) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var granted by remember { mutableStateOf(context.canRecord()) }
    var askedAutomatically by rememberSaveable { mutableStateOf(false) }
    var openSettings by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { result ->
        granted = result
        // After a definitive denial the system no longer shows the dialog.
        openSettings = !result && activity?.canAskAgain() == false
    }

    LaunchedEffect(Unit) {
        if (!granted && !askedAutomatically) {
            askedAutomatically = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LifecycleResumeEffect(granted) {
        // The permission may have been changed in the system settings meanwhile.
        granted = context.canRecord()
        if (granted) viewModel.startListening()
        onPauseOrDispose { viewModel.stopListening() }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (granted) {
            val state by viewModel.state.collectAsStateWithLifecycle()
            TunerScreen(
                state = state,
                onInstrument = viewModel::selectInstrument,
                onString = viewModel::selectString,
                onAuto = viewModel::setAuto,
                onRetry = viewModel::startListening,
            )
        } else {
            MessageScreen(
                message = stringResource(R.string.permission_rationale),
                button = stringResource(
                    if (openSettings) R.string.permission_settings else R.string.permission_grant,
                ),
                onClick = {
                    if (openSettings) {
                        context.openAppSettings()
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
            )
        }
    }
}

@Composable
fun TunerScreen(
    state: TunerState,
    onInstrument: (Instrument) -> Unit,
    onString: (InstrumentString) -> Unit,
    onAuto: (Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    if (state.microphoneFailed) {
        MessageScreen(stringResource(R.string.microphone_error), stringResource(R.string.retry), onRetry)
        return
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            InstrumentPicker(state.instrument, onInstrument)
            AutoSwitch(state.auto, onAuto)
            TunerGauge(state.reading?.cents)
            ReadingText(state)
            StringPicker(state, onString)
        }
    }
}

@Composable
private fun InstrumentPicker(current: Instrument, onSelect: (Instrument) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Instrument.entries.forEachIndexed { index, instrument ->
            SegmentedButton(
                selected = instrument == current,
                onClick = { onSelect(instrument) },
                shape = SegmentedButtonDefaults.itemShape(index, Instrument.entries.size),
                icon = {},
            ) {
                Text(stringResource(instrument.label), maxLines = 1)
            }
        }
    }
}

private val Instrument.label: Int
    get() = when (this) {
        Instrument.GUITAR_6 -> R.string.instrument_guitar6
        Instrument.GUITAR_12 -> R.string.instrument_guitar12
        Instrument.UKULELE -> R.string.instrument_ukulele
    }

@Composable
private fun AutoSwitch(auto: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = auto, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.auto_mode), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (auto) R.string.auto_mode_on_hint else R.string.auto_mode_off_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = auto, onCheckedChange = null)
    }
}

@Composable
private fun ReadingText(state: TunerState) {
    val reading = state.reading
    val string = reading?.string ?: state.selected
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val color = reading?.let { deviationColor(it.cents) } ?: muted

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = string?.let { noteLabel(it) } ?: buildAnnotatedString { append("–") },
            fontSize = 72.sp,
            lineHeight = 80.sp,
            fontWeight = FontWeight.Bold,
            color = if (reading == null) muted else color,
        )
        Text(
            text = stringResource(
                when {
                    reading == null -> R.string.status_play
                    reading.inTune -> R.string.status_in_tune
                    reading.cents < 0 -> R.string.status_tighten
                    else -> R.string.status_loosen
                },
            ),
            style = MaterialTheme.typography.titleLarge,
            color = color,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        // Both lines are always present so that the layout does not jump when sound comes and goes.
        Text(
            text = reading?.let { stringResource(R.string.cents, signed(it.cents.roundToInt())) } ?: "",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = when {
                reading != null ->
                    leftToRight("${hertz(reading.frequency)}  →  ${hertz(reading.string.frequency)}")
                string != null -> stringResource(R.string.target_frequency, hertz(string.frequency))
                else -> ""
            },
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
        )
    }
}

private fun signed(value: Int) = leftToRight(
    when {
        value > 0 -> "+$value"
        value < 0 -> "−${-value}"
        else -> "0"
    },
)

@Composable
private fun hertz(frequency: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    // Western digits everywhere, as in the note octaves and string numbers.
    val format = remember(locale) {
        val latinDigits = Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("nu", "latn").build()
        NumberFormat.getInstance(latinDigits).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    return leftToRight("${format.format(frequency)} Hz")
}

/** Keeps signs, numbers and units in order inside right-to-left text. */
private fun leftToRight(text: String) = "\u2066$text\u2069"

@Composable
private fun noteName(string: InstrumentString) =
    if (string.noteName == "B") stringResource(R.string.note_b) else string.noteName

/** One column per string; on a 12-string guitar the second string of each pair is in a lower row. */
@Composable
private fun StringPicker(state: TunerState, onSelect: (InstrumentString) -> Unit) {
    // Strings keep their physical order in right-to-left languages too.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.instrument.strings.groupBy { it.secondary }.values.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { string ->
                        // Unison strings cannot be told apart by sound, so both light up in auto mode.
                        val active = state.selected?.let { it == string }
                            ?: (state.reading?.string?.midi == string.midi)
                        StringButton(string, active, { onSelect(string) }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun StringButton(
    string: InstrumentString,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(
        if (string.secondary) R.string.string_octave_description else R.string.string_description,
        string.number.toString(),
        noteName(string) + string.octave,
    )
    Surface(
        selected = active,
        onClick = onClick,
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (active) colors.secondaryContainer else colors.surfaceVariant,
        contentColor = if (active) colors.onSecondaryContainer else colors.onSurface,
        border = BorderStroke(2.dp, if (active) colors.primary else Color.Transparent),
    ) {
        Column(
            modifier = Modifier.clearAndSetSemantics { contentDescription = description },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(noteLabel(string), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(string.number.toString(), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Note name with the octave as a subscript, e.g. E₂. */
@Composable
private fun noteLabel(string: InstrumentString) = buildAnnotatedString {
    append(noteName(string))
    withStyle(SpanStyle(fontSize = 0.5.em, baselineShift = BaselineShift(-0.2f))) {
        append(string.octave.toString())
    }
}

@Composable
private fun MessageScreen(message: String, button: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Button(onClick) { Text(button) }
    }
}

private fun Context.canRecord() =
    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun Activity.canAskAgain() =
    shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)

private fun Context.openAppSettings() = startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
)
