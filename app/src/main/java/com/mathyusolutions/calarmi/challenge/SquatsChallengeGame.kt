package com.mathyusolutions.calarmi.challenge

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.mathyusolutions.calarmi.R
import com.mathyusolutions.calarmi.model.WakeChallenge
import com.mathyusolutions.calarmi.ui.theme.DS

/**
 * Sentadillas con el teléfono en la mano, delante del pecho. El acelerómetro
 * nota cada bajada y subida (ver `SquatDetector`); caminar o sacudir el
 * teléfono no cuentan. Sin acelerómetro el reto pasa a ser «Sacudir», que a su
 * vez ofrece «Continuar».
 */
@Composable
fun SquatsChallengeGame(difficulty: WakeChallenge.Difficulty, onSolved: () -> Unit, modifier: Modifier = Modifier) {
    val accelerometer = rememberSensor(Sensor.TYPE_ACCELEROMETER)
    if (accelerometer == null) {
        ShakeChallengeGame(difficulty, onSolved, modifier)
        return
    }

    val haptics = rememberChallengeHaptics()
    val required = SquatRules.required(difficulty)
    val detector = remember { SquatDetector() }
    var squats by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }

    SensorListenerEffect(if (!done) accelerometer else null) { event ->
        val g = SensorManager.GRAVITY_EARTH
        val magnitude = ShakeDetector.magnitude(event.values[0] / g, event.values[1] / g, event.values[2] / g)
        if (!detector.process(magnitude, event.timestamp / 1e9) || done) return@SensorListenerEffect
        squats = detector.squats
        if (squats >= required) {
            done = true
            onSolved()
        } else {
            haptics.soft()
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(DS.lg)) {
        GameCaption(stringResource(R.string.challenges_squats_title))
        CounterRing(
            icon = Icons.Filled.AccessibilityNew,
            count = squats,
            required = required,
            unit = stringResource(R.string.challenges_squats_unit),
            wiggle = false,
        )
        Text(
            stringResource(R.string.challenges_squats_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
