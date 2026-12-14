package com.mathyusolutions.calarmi.challenge

import androidx.compose.ui.geometry.Offset
import com.mathyusolutions.calarmi.model.WakeChallenge.Difficulty
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

// Las reglas de los retos, sin nada de interfaz: lo que hay que comprobar con
// pruebas unitarias. Las cifras son las mismas que en iOS para que un reto
// cueste lo mismo en los dos teléfonos.

// MARK: - Cálculo

/**
 * Una operación con su resultado. Los operandos se eligen para que el
 * resultado sea siempre un entero no negativo, así el teclado no necesita
 * signo menos.
 */
data class MathProblem(val text: String, val answer: Int) {
    companion object {
        /** Tres operaciones seguidas. */
        const val TOTAL = 3

        /** Tope de cifras que admite el teclado. */
        const val MAX_DIGITS = 6

        fun random(difficulty: Difficulty, random: Random = Random.Default): MathProblem = when (difficulty) {
            Difficulty.EASY -> {
                // Suma o resta de dos cifras: 47 + 38, 83 − 29.
                val a = (10..99).random(random)
                val b = (10..99).random(random)
                if (random.nextBoolean()) {
                    MathProblem("$a + $b", a + b)
                } else {
                    val hi = maxOf(a, b)
                    val lo = minOf(a, b)
                    MathProblem("$hi − $lo", hi - lo)
                }
            }
            Difficulty.MEDIUM -> {
                // Multiplicación de una cifra por dos, o suma y resta encadenadas.
                if (random.nextBoolean()) {
                    val a = (3..9).random(random)
                    val b = (12..29).random(random)
                    MathProblem("$a × $b", a * b)
                } else {
                    val a = (20..99).random(random)
                    val b = (10..99).random(random)
                    val c = (1..minOf(a + b, 60)).random(random)
                    MathProblem("$a + $b − $c", a + b - c)
                }
            }
            Difficulty.HARD -> {
                // Multiplicación de dos cifras más un sumando: 23 × 7 + 45.
                val a = (12..29).random(random)
                val b = (3..9).random(random)
                val c = (10..99).random(random)
                MathProblem("$a × $b + $c", a * b + c)
            }
        }
    }
}

// MARK: - Memoria

/** Un «Simón» de 3×3: tres rondas, cada una con una casilla más. */
object MemoryRules {
    const val TOTAL_ROUNDS = 3
    const val TILES = 9

    fun startLength(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 3
        Difficulty.MEDIUM -> 4
        Difficulty.HARD -> 5
    }

    /** Casillas al azar sin dos iguales seguidas, que serían ambiguas al verlas. */
    fun makeSequence(length: Int, random: Random = Random.Default): List<Int> {
        val result = mutableListOf<Int>()
        while (result.size < length) {
            val next = random.nextInt(TILES)
            if (next != result.lastOrNull()) result += next
        }
        return result
    }
}

// MARK: - Ordenar números

/** Una tabla de Schulte: los números del 1 al N revueltos en una cuadrícula. */
object OrderRules {
    fun count(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 9
        Difficulty.MEDIUM -> 16
        Difficulty.HARD -> 20
    }

    fun columns(difficulty: Difficulty): Int = if (difficulty == Difficulty.EASY) 3 else 4

    /**
     * Ancho entre alto de la cuadrícula entera. Sale de las medidas de iOS
     * (360 pt de ancho y casillas de 96, 72 o 58 pt de alto) para que las cinco
     * filas de difícil quepan junto a la cabecera.
     */
    fun aspectRatio(difficulty: Difficulty): Float = when (difficulty) {
        Difficulty.EASY -> 1.18f
        Difficulty.MEDIUM -> 1.15f
        Difficulty.HARD -> 1.12f
    }

    /** Revuelve solo los números que faltan; los ya tocados se quedan en su sitio. */
    fun reshuffleRemaining(numbers: List<Int>, next: Int, random: Random = Random.Default): List<Int> {
        val positions = numbers.indices.filter { numbers[it] >= next }
        val values = positions.map { numbers[it] }.shuffled(random)
        val result = numbers.toMutableList()
        positions.forEachIndexed { i, position -> result[position] = values[i] }
        return result
    }
}

// MARK: - Parejas

/** El juego de memoria con cartas: parejas de emojis boca abajo. */
object PairsRules {
    val pool = listOf(
        "🌞", "🍳", "☕️", "🐣", "🚀", "🎧", "🧠", "🏃‍♀️",
        "🍋", "🪐", "🎸", "🧃", "🌈", "🦄", "🍩", "🛼",
    )

    fun pairCount(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 3
        Difficulty.MEDIUM -> 4
        Difficulty.HARD -> 6
    }

    fun columns(difficulty: Difficulty): Int = if (difficulty == Difficulty.EASY) 3 else 4

    /** Las cartas ya barajadas: cada emoji elegido, dos veces. */
    fun deal(difficulty: Difficulty, random: Random = Random.Default): List<String> {
        val chosen = pool.shuffled(random).take(pairCount(difficulty))
        return (chosen + chosen).shuffled(random)
    }
}

// MARK: - Colores (Stroop)

/** Los seis colores del juego. El nombre y la tinta los pone la interfaz. */
enum class StroopColor { RED, GREEN, BLUE, YELLOW, PURPLE, ORANGE }

/** Una ronda: la palabra, la tinta con la que se pinta y las muestras a elegir. */
data class StroopRound(val word: StroopColor, val ink: StroopColor, val options: List<StroopColor>) {
    companion object {
        /**
         * Palabra y tinta siempre distintas. La tinta cambia respecto a la ronda
         * anterior para que no valga repetir la misma muestra. Entre las opciones
         * están siempre la tinta y el color de la palabra (el señuelo), y el resto
         * se rellena al azar; todo barajado para que la posición no delate nada.
         */
        fun random(optionCount: Int, avoiding: StroopRound?, random: Random = Random.Default): StroopRound {
            val all = StroopColor.entries
            val ink = all.filter { it != avoiding?.ink }.random(random)
            val word = all.filter { it != ink }.random(random)
            val others = all.filter { it != ink && it != word }.shuffled(random)
            val options = listOf(ink, word) + others.take(maxOf(0, optionCount - 2))
            return StroopRound(word, ink, options.shuffled(random))
        }
    }
}

object ColorsRules {
    fun totalRounds(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 5
        Difficulty.MEDIUM -> 8
        Difficulty.HARD -> 12
    }

    fun optionCount(difficulty: Difficulty): Int = if (difficulty == Difficulty.HARD) 6 else 4
}

// MARK: - El distinto

/** Una cuadrícula del mismo emoji con uno muy parecido colado en `oddIndex`. */
data class OddRound(val round: Int, val common: String, val odd: String, val oddIndex: Int)

object OddRules {
    /** Parejas que se confunden a simple vista. Se usan en cualquier orientación. */
    val pairs: List<Pair<String, String>> = listOf(
        "😀" to "😃", "🐶" to "🐺", "🍎" to "🍅", "🌝" to "🌚", "⚽️" to "🏐",
        "🟢" to "🟩", "🐱" to "🐯", "🍪" to "🥯", "🌷" to "🌹", "🦋" to "🐛",
        "🚗" to "🚕", "🧁" to "🍰", "🐭" to "🐹", "🌙" to "🌛", "🍊" to "🍑",
    )

    fun totalRounds(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 4
        Difficulty.MEDIUM -> 6
        Difficulty.HARD -> 8
    }

    fun columns(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 3
        Difficulty.MEDIUM -> 4
        Difficulty.HARD -> 5
    }

    /**
     * Elige una pareja distinta de la anterior, una orientación al azar y la
     * posición del distinto.
     */
    fun newRound(round: Int, previousCommon: String?, cellCount: Int, random: Random = Random.Default): OddRound {
        val candidates = pairs.filter { it.first != previousCommon && it.second != previousCommon }
        val pair = candidates.ifEmpty { pairs }.random(random)
        val flipped = random.nextBoolean()
        return OddRound(
            round = round,
            common = if (flipped) pair.second else pair.first,
            odd = if (flipped) pair.first else pair.second,
            oddIndex = random.nextInt(cellCount),
        )
    }
}

// MARK: - Escribir

object TypingRules {
    fun total(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 1
        Difficulty.MEDIUM -> 2
        Difficulty.HARD -> 3
    }

    /**
     * Sin espacios ni saltos de línea al final (un espacio tras la última
     * palabra no cuenta como error) y en forma NFC: algunos teclados mandan la
     * tilde como carácter aparte y «í» tiene que valer igual que «í».
     */
    fun normalize(text: String): String = Normalizer.normalize(text.trimEnd(), Normalizer.Form.NFC)

    /**
     * Posición del primer carácter escrito que no coincide con la frase
     * (también si se escribió de más), o null si todo va bien hasta ahora.
     */
    fun mismatchIndex(phrase: String, input: String): Int? {
        val target = normalize(phrase)
        val typed = normalize(input)
        for (i in typed.indices) {
            if (i >= target.length || target[i] != typed[i]) return i
        }
        return null
    }

    fun typedLength(input: String): Int = normalize(input).length

    fun matches(phrase: String, input: String): Boolean = normalize(input) == normalize(phrase)
}

// MARK: - Sacudir

object ShakeRules {
    fun required(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 20
        Difficulty.MEDIUM -> 35
        Difficulty.HARD -> 50
    }
}

/**
 * Cuenta sacudidas con el acelerómetro. Una sacudida es un pico en el que el
 * módulo de la aceleración se aleja más de 0,8 g de 1 g (la gravedad en
 * reposo). Tras contar una, hay que volver a la calma (menos de 0,4 g) y dejar
 * pasar 150 ms antes de la siguiente: así un solo meneo no cuenta varias veces.
 */
class ShakeDetector {
    var shakes = 0
        private set
    private var lastShake = Double.NEGATIVE_INFINITY
    private var armed = true

    /** `magnitude` en g, `time` en segundos. Devuelve si contó una sacudida. */
    fun process(magnitude: Double, time: Double): Boolean {
        val deviation = kotlin.math.abs(magnitude - 1)
        if (deviation < REARM) {
            armed = true
            return false
        }
        if (!armed || deviation <= THRESHOLD || time - lastShake < DEBOUNCE) return false
        armed = false
        lastShake = time
        shakes += 1
        return true
    }

    companion object {
        const val THRESHOLD = 0.8
        const val REARM = 0.4
        const val DEBOUNCE = 0.15

        fun magnitude(x: Float, y: Float, z: Float): Double = sqrt((x * x + y * y + z * z).toDouble())
    }
}

// MARK: - Caminar

object StepsRules {
    fun required(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 15
        Difficulty.MEDIUM -> 30
        Difficulty.HARD -> 50
    }
}

/**
 * Pasos a partir del acelerómetro (sin permisos: el detector de pasos del
 * sistema pediría el de actividad física). Al caminar con el teléfono en la mano el
 * módulo de la aceleración sube y baja unas dos veces por segundo: se suaviza
 * para quitar el temblor y cada vez que cruza hacia arriba 1,08 g cuenta un
 * paso; para contar otro tiene que bajar antes de 0,97 g y pasar al menos
 * 300 ms (nadie da más de tres pasos por segundo).
 */
class StepPeakDetector {
    var steps = 0
        private set
    private var smoothed = 1.0
    private var above = false
    private var lastStep = Double.NEGATIVE_INFINITY

    /** `magnitude` en g, `time` en segundos. Devuelve si contó un paso. */
    fun process(magnitude: Double, time: Double): Boolean {
        smoothed += ALPHA * (magnitude - smoothed)
        if (!above && smoothed > HIGH) {
            above = true
            if (time - lastStep >= MIN_INTERVAL) {
                lastStep = time
                steps += 1
                return true
            }
        } else if (above && smoothed < LOW) {
            above = false
        }
        return false
    }

    companion object {
        const val ALPHA = 0.25
        const val HIGH = 1.08
        const val LOW = 0.97
        const val MIN_INTERVAL = 0.3
    }
}

// MARK: - Flexiones

object PushupRules {
    fun required(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 5
        Difficulty.MEDIUM -> 10
        Difficulty.HARD -> 15
    }

    /**
     * Si el sensor de proximidad ve algo cerca. Como el sistema en las llamadas:
     * por debajo de 5 cm o del alcance del sensor (muchos solo dan dos valores,
     * 0 y su alcance máximo).
     */
    fun isNear(distance: Float, maximumRange: Float): Boolean {
        val limit = if (maximumRange > 0f) minOf(5f, maximumRange) else 5f
        return distance >= 0f && distance < limit
    }
}

/**
 * Cuenta flexiones con el teléfono en el suelo, boca arriba, bajo la cara. Bajar
 * es que la cara tape el sensor de proximidad o que la nariz o la barbilla toquen
 * la pantalla (lo que pase primero; si pasan las dos cosas es una sola bajada), y
 * la flexión cuenta al volver a subir. Solo vale si al bajar el teléfono estaba
 * plano y boca arriba (`FaceUpTracker`), y entre dos tienen que pasar 0,6 s.
 */
class PushupCounter {
    var reps = 0
        private set

    /** Si ahora mismo se está abajo (cerca del sensor o tocando la pantalla). */
    var isDown = false
        private set

    private var near = false
    private var touching = false
    private var validDown = false
    private var lastRep = Double.NEGATIVE_INFINITY

    /** `time` en segundos. Devuelve si contó una flexión. */
    fun setNear(value: Boolean, flat: Boolean, time: Double): Boolean {
        near = value
        return update(flat, time)
    }

    fun setTouching(value: Boolean, flat: Boolean, time: Double): Boolean {
        touching = value
        return update(flat, time)
    }

    private fun update(flat: Boolean, time: Double): Boolean {
        val down = near || touching
        if (down == isDown) return false
        isDown = down
        if (down) {
            validDown = flat
            return false
        }
        if (!validDown || time - lastRep < MIN_INTERVAL) return false
        lastRep = time
        reps += 1
        return true
    }

    companion object {
        const val MIN_INTERVAL = 0.6
    }
}

/**
 * Hombros y muñecas de un fotograma de la cámara, en la imagen ya derecha: `y`
 * de 0 (arriba) a 1 (abajo). `null` = ese punto no se ve con confianza.
 */
data class PushupJoints(
    val leftShoulderY: Double?,
    val rightShoulderY: Double?,
    val leftWristY: Double?,
    val rightWristY: Double?,
)

/**
 * Cuenta flexiones con la cámara: el teléfono de pie en el suelo, delante de la
 * persona (o de lado), y un modelo de postura (MediaPipe en Android, Vision en
 * iOS) que da hombros y muñecas en cada fotograma.
 *
 * Lo que se mide es cuánto están los hombros por encima de las manos en la
 * imagen. Arriba, con los brazos estirados, es lo máximo (la referencia `top`,
 * que se aprende sola); abajo, los hombros casi llegan a las manos. Así da igual
 * la distancia a la cámara, si se mira de frente o de lado y cómo se doblen los
 * codos. Baja por debajo del 55 % de la referencia y sube por encima del 80 %:
 * la flexión cuenta al subir.
 *
 * No cuenta si las manos se movieron durante la bajada (más del 30 % de la
 * referencia): con las manos apoyadas en el suelo no se mueven, y así no vale
 * subir y bajar los brazos delante de la cámara sentado en la cama. Si una mano
 * deja de verse un momento se usa dónde estaba, y si la persona entera deja de
 * verse (abajo la cara puede taparlo todo) el conteo sigue donde iba.
 */
class CameraPushupCounter {
    enum class Phase {
        /** Nadie a la vista (o nadie en mucho rato). */
        SEARCHING,

        /** Se ve a alguien, pero no en posición: demasiado lejos o sin los brazos estirados. */
        GET_READY,

        /** Arriba, con los brazos estirados: toca bajar. */
        UP,

        /** Abajo: toca subir. */
        DOWN,
    }

    var reps = 0
        private set
    var phase = Phase.SEARCHING
        private set

    /** Si en el último segundo se vio a alguien (hombros y manos). */
    var isVisible = false
        private set

    private var smoothed = Double.NaN
    private var lastTime = Double.NaN
    private var top = 0.0
    private var lastSeen = Double.NEGATIVE_INFINITY
    private val wristMemory = doubleArrayOf(Double.NaN, Double.NaN)
    private val wristSeen = doubleArrayOf(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY)
    private var wristRef = Double.NaN
    private var validDown = false
    private var lastRep = Double.NEGATIVE_INFINITY

    /** `time` en segundos; `joints` null si no se detectó a nadie. Devuelve si contó una flexión. */
    fun process(joints: PushupJoints?, time: Double): Boolean {
        val measure = joints?.let { measure(it, time) }
        if (measure == null) {
            isVisible = time - lastSeen <= LOST_AFTER
            if (time - lastSeen > FORGET_AFTER) phase = Phase.SEARCHING
            return false
        }
        val (distance, wristY) = measure
        isVisible = true
        lastSeen = time

        val dt = if (lastTime.isNaN()) 0.0 else (time - lastTime).coerceIn(0.0, 0.5)
        lastTime = time
        smoothed = if (smoothed.isNaN() || dt == 0.0) distance else smoothed + (1 - exp(-dt / TAU)) * (distance - smoothed)
        val s = smoothed

        // La referencia sube al momento y baja despacio (no estando abajo), por si
        // la persona se acerca o se aleja, o un fotograma raro la infló.
        if (s > top) {
            top = s
        } else if (phase != Phase.DOWN) {
            top += (1 - exp(-dt / TOP_DECAY)) * (s - top)
        }
        if (top < MIN_TOP) {
            phase = Phase.GET_READY
            return false
        }

        when (phase) {
            Phase.SEARCHING, Phase.GET_READY -> {
                if (s >= UP_RATIO * top) {
                    phase = Phase.UP
                    wristRef = wristY
                } else {
                    phase = Phase.GET_READY
                }
            }
            Phase.UP -> {
                wristRef = if (wristRef.isNaN()) wristY else wristRef + 0.3 * (wristY - wristRef)
                if (s < DOWN_RATIO * top) {
                    phase = Phase.DOWN
                    validDown = true
                }
            }
            Phase.DOWN -> {
                if (abs(wristY - wristRef) > WRIST_TOLERANCE * top) validDown = false
                if (s > UP_RATIO * top) {
                    phase = Phase.UP
                    wristRef = wristY
                    if (validDown && time - lastRep >= MIN_INTERVAL) {
                        lastRep = time
                        reps += 1
                        return true
                    }
                }
            }
        }
        return false
    }

    /**
     * Cuánto están los hombros por encima de las manos (media de los lados que
     * se ven) y la altura media de las manos. Una mano que no se ve vale donde
     * estaba hace poco: apoyada en el suelo no se mueve.
     */
    private fun measure(j: PushupJoints, time: Double): Pair<Double, Double>? {
        val shoulders = arrayOf(j.leftShoulderY, j.rightShoulderY)
        val wrists = arrayOf(j.leftWristY, j.rightWristY)
        var distance = 0.0
        var wrist = 0.0
        var sides = 0
        for (side in 0..1) {
            val w = wrists[side]
            if (w != null) {
                wristMemory[side] = w
                wristSeen[side] = time
            }
            val shoulder = shoulders[side] ?: continue
            val wristY = w ?: wristMemory[side].takeIf { time - wristSeen[side] <= WRIST_MEMORY } ?: continue
            distance += wristY - shoulder
            wrist += wristY
            sides += 1
        }
        if (sides == 0) return null
        return distance / sides to wrist / sides
    }

    companion object {
        const val TAU = 0.08
        const val TOP_DECAY = 5.0
        const val MIN_TOP = 0.06
        const val DOWN_RATIO = 0.55
        const val UP_RATIO = 0.8
        const val WRIST_TOLERANCE = 0.3
        const val WRIST_MEMORY = 3.0
        const val MIN_INTERVAL = 0.6
        const val LOST_AFTER = 1.0
        const val FORGET_AFTER = 5.0
    }
}

/**
 * Si el teléfono está plano y boca arriba. Recibe el acelerómetro en g con la
 * convención de iOS (boca arriba, z = −1) y lo suaviza para quedarse con la
 * gravedad. Con histéresis, para que no parpadee: pasa a plano con menos de 30°
 * de inclinación y deja de estarlo con más de 40°.
 */
class FaceUpTracker {
    var isFlat = false
        private set

    private var gx = 0.0
    private var gy = 0.0
    private var gz = 0.0
    private var lastTime = Double.NaN

    /** `time` en segundos. Devuelve si está plano. */
    fun process(x: Double, y: Double, z: Double, time: Double): Boolean {
        if (lastTime.isNaN()) {
            gx = x
            gy = y
            gz = z
        } else {
            val alpha = 1 - exp(-(time - lastTime).coerceIn(0.0, 0.1) / TAU)
            gx += alpha * (x - gx)
            gy += alpha * (y - gy)
            gz += alpha * (z - gz)
        }
        lastTime = time
        val norm = sqrt(gx * gx + gy * gy + gz * gz)
        // Coseno del ángulo entre la pantalla y el techo.
        val up = if (norm < 0.5) 0.0 else -gz / norm
        isFlat = up > if (isFlat) COS_LEAVE else COS_ENTER
        return isFlat
    }

    companion object {
        const val TAU = 0.25
        const val COS_ENTER = 0.866 // 30°
        const val COS_LEAVE = 0.766 // 40°
    }
}

// MARK: - Sentadillas

object SquatRules {
    fun required(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 10
        Difficulty.MEDIUM -> 15
        Difficulty.HARD -> 25
    }
}

/**
 * Cuenta sentadillas con el teléfono en la mano a partir del módulo de la
 * aceleración (en g), que no depende de cómo se sujete. Al empezar a bajar el
 * módulo cae por debajo de 1 g; al frenar abajo y empujar para subir pasa de
 * 1 g un buen rato (el «fondo»); al llegar arriba vuelve a caer.
 *
 * Se suaviza con una constante de tiempo de 0,15 s, así que da igual a qué ritmo
 * entregue el sensor. Una sentadilla cuenta al terminar el fondo si: antes hubo
 * una bajada (menos de 0,95 g), el fondo pasó de 1,06 g, estuvo por encima de
 * 1,02 g al menos 0,35 s (un paso o una sacudida duran mucho menos), ninguna
 * lectura pasó de 2,5 g (golpes y sacudidas fuertes) y pasaron 0,9 s desde la
 * anterior. El fondo termina al caer por debajo de 0,95 g o tras 0,5 s quieto
 * cerca de 1 g (una pausa abajo, o una subida tan suave que no frena).
 */
class SquatDetector {
    var squats = 0
        private set

    private enum class State {
        /** Esperando una bajada: así coger el teléfono no cuenta. */
        UNARMED,

        /** Hubo una bajada: el próximo fondo puede contar. */
        ARMED,

        /** Por encima de 1 g: frenando abajo y empujando para subir. */
        BOTTOM,
    }

    private var state = State.UNARMED
    private var smoothed = 1.0
    private var lastTime = Double.NaN
    private var rawMax = 0.0
    private var bottomStart = 0.0
    private var lastAboveMid = 0.0
    private var peak = 0.0
    private var quietSince = Double.NaN
    private var lastSquat = Double.NEGATIVE_INFINITY

    /** `magnitude` en g, `time` en segundos. Devuelve si contó una sentadilla. */
    fun process(magnitude: Double, time: Double): Boolean {
        if (lastTime.isNaN()) {
            smoothed = magnitude
        } else {
            val alpha = 1 - exp(-(time - lastTime).coerceIn(0.0, 0.1) / TAU)
            smoothed += alpha * (magnitude - smoothed)
        }
        lastTime = time
        val s = smoothed
        when (state) {
            State.UNARMED -> {
                if (s < LOW) {
                    state = State.ARMED
                    rawMax = magnitude
                }
            }
            State.ARMED -> {
                rawMax = maxOf(rawMax, magnitude)
                if (s > MID) {
                    state = State.BOTTOM
                    bottomStart = time
                    lastAboveMid = time
                    peak = s
                    quietSince = Double.NaN
                }
            }
            State.BOTTOM -> {
                rawMax = maxOf(rawMax, magnitude)
                peak = maxOf(peak, s)
                when {
                    s >= MID -> {
                        lastAboveMid = time
                        quietSince = Double.NaN
                    }
                    s < LOW -> return endBottom(time, byDip = true)
                    quietSince.isNaN() -> quietSince = time
                    time - quietSince >= QUIET -> return endBottom(time, byDip = false)
                }
            }
        }
        return false
    }

    private fun endBottom(time: Double, byDip: Boolean): Boolean {
        val counts = peak >= HIGH &&
            lastAboveMid - bottomStart >= MIN_BOTTOM &&
            rawMax <= MAX_RAW &&
            time - lastSquat >= MIN_INTERVAL
        // Si terminó en una caída, esa caída ya es la bajada de la siguiente.
        // Si terminó quieto y contó, hay que esperar otra bajada: si no, la
        // subida tras una pausa abajo contaría como otra sentadilla.
        state = if (counts && !byDip) State.UNARMED else State.ARMED
        rawMax = 0.0
        if (!counts) return false
        lastSquat = time
        squats += 1
        return true
    }

    companion object {
        const val TAU = 0.15
        const val HIGH = 1.06
        const val MID = 1.02
        const val LOW = 0.95
        const val MIN_BOTTOM = 0.35
        const val QUIET = 0.5
        const val MIN_INTERVAL = 0.9
        const val MAX_RAW = 2.5
    }
}

// MARK: - Laberinto

/**
 * La bola, en coordenadas de casilla (el centro de la casilla (0,0) es
 * (0,5, 0,5)). Mutable como un `struct` de Swift: se copia, se mueve la copia
 * y se publica.
 */
data class TiltMazeBall(var x: Double, var y: Double, var vx: Double = 0.0, var vy: Double = 0.0) {
    /**
     * Desplaza en X y, si la caja de la bola entra en una pared, la deja pegada
     * a ella. Devuelve si chocó. Como el paso es menor que una casilla, solo
     * puede haber entrado en la columna siguiente en el sentido del movimiento,
     * y se comprueba en todas las filas que la caja cubre (así tampoco se cuela
     * por una esquina).
     */
    fun moveX(dx: Double, maze: TiltMazeGrid): Boolean {
        if (dx == 0.0) return false
        x += dx
        val rows = floor(y - RADIUS).toInt()..floor(y + RADIUS).toInt()
        if (dx > 0) {
            val col = floor(x + RADIUS).toInt()
            if (rows.any { maze.isWall(it, col) }) {
                x = col - RADIUS - EPSILON
                return true
            }
        } else {
            val col = floor(x - RADIUS).toInt()
            if (rows.any { maze.isWall(it, col) }) {
                x = col + 1 + RADIUS + EPSILON
                return true
            }
        }
        return false
    }

    fun moveY(dy: Double, maze: TiltMazeGrid): Boolean {
        if (dy == 0.0) return false
        y += dy
        val cols = floor(x - RADIUS).toInt()..floor(x + RADIUS).toInt()
        if (dy > 0) {
            val row = floor(y + RADIUS).toInt()
            if (cols.any { maze.isWall(row, it) }) {
                y = row - RADIUS - EPSILON
                return true
            }
        } else {
            val row = floor(y - RADIUS).toInt()
            if (cols.any { maze.isWall(row, it) }) {
                y = row + 1 + RADIUS + EPSILON
                return true
            }
        }
        return false
    }

    companion object {
        /**
         * Radio de colisión en casillas: menor que media casilla para que la bola
         * quepa por los pasillos y pueda doblar las esquinas.
         */
        const val RADIUS = 0.3

        /**
         * Holgura con la que se deja la bola al chocar: justo fuera de la pared,
         * nunca sobre el borde exacto de la casilla.
         */
        private const val EPSILON = 0.001

        fun at(row: Int, col: Int) = TiltMazeBall(x = col + 0.5, y = row + 0.5)
    }
}

/**
 * Un laberinto cuadrado de casillas: `#` pared, `.` pasillo, `S` salida de la
 * bola y `E` meta. Fuera del tablero todo es pared.
 */
class TiltMazeGrid(val lines: List<String>) {
    val size: Int = lines.size
    private val walls: List<List<Boolean>> = lines.map { line -> line.map { it == '#' } }
    val start: Pair<Int, Int> = find('S')
    val exit: Pair<Int, Int> = find('E')

    private fun find(mark: Char): Pair<Int, Int> {
        lines.forEachIndexed { row, line ->
            val col = line.indexOf(mark)
            if (col >= 0) return row to col
        }
        return 0 to 0
    }

    fun isWall(row: Int, col: Int): Boolean {
        val cells = walls.getOrNull(row) ?: return true
        return cells.getOrNull(col) ?: true
    }

    fun isExit(ball: TiltMazeBall): Boolean =
        floor(ball.x).toInt() == exit.second && floor(ball.y).toInt() == exit.first
}

/** Resultado de un paso de la simulación: la bola movida y si chocó con ganas. */
data class TiltStep(val ball: TiltMazeBall, val bumpSpeed: Double)

object TiltPhysics {
    /** Aceleración en casillas/s² con el teléfono de canto (gravedad entera). */
    const val GRAVITY_GAIN = 15.0

    /** Rozamiento: la velocidad decae a exp(-friction · t). */
    const val FRICTION = 2.2

    /** Tope en casillas/s: con él un fotograma nunca atraviesa una pared. */
    const val MAX_SPEED = 6.0

    /** Cuánto rebota la bola al chocar (0 = se queda pegada). */
    const val RESTITUTION = 0.2

    /** Por debajo de esta inclinación el teléfono cuenta como plano. */
    const val DEAD_ZONE = 0.03

    /** Paso máximo por iteración al arrastrar con el dedo, en casillas. */
    const val DRAG_STEP = 0.2

    /**
     * Un paso de la simulación. `gx` y `gy` son la gravedad en g con la
     * convención de iOS: x hacia la derecha de la pantalla, y hacia arriba (en
     * vertical `gy` es negativa y la bola cae hacia abajo).
     */
    fun step(ball: TiltMazeBall, gx: Double, gy: Double, dt: Double, maze: TiltMazeGrid): TiltStep {
        val b = ball.copy()
        val ax = if (kotlin.math.abs(gx) < DEAD_ZONE) 0.0 else gx
        val ay = if (kotlin.math.abs(gy) < DEAD_ZONE) 0.0 else gy
        b.vx += ax * GRAVITY_GAIN * dt
        b.vy += -ay * GRAVITY_GAIN * dt

        val damping = exp(-FRICTION * dt)
        b.vx *= damping
        b.vy *= damping

        val speed = hypot(b.vx, b.vy)
        if (speed > MAX_SPEED) {
            b.vx *= MAX_SPEED / speed
            b.vy *= MAX_SPEED / speed
        }

        var bump = 0.0
        if (b.moveX(b.vx * dt, maze)) {
            bump = maxOf(bump, kotlin.math.abs(b.vx))
            b.vx = -b.vx * RESTITUTION
        }
        if (b.moveY(b.vy * dt, maze)) {
            bump = maxOf(bump, kotlin.math.abs(b.vy))
            b.vy = -b.vy * RESTITUTION
        }
        return TiltStep(b, bump)
    }

    /**
     * Sin sensores: la bola sigue al dedo en pasitos cortos, resolviendo las
     * paredes en cada uno, así no salta a través de ellas.
     */
    fun drag(ball: TiltMazeBall, targetX: Double, targetY: Double, maze: TiltMazeGrid): TiltMazeBall {
        val b = ball.copy(vx = 0.0, vy = 0.0)
        repeat(64) {
            val dx = targetX - b.x
            val dy = targetY - b.y
            if (kotlin.math.abs(dx) < 0.01 && kotlin.math.abs(dy) < 0.01) return b
            val before = b.copy()
            b.moveX(dx.coerceIn(-DRAG_STEP, DRAG_STEP), maze)
            b.moveY(dy.coerceIn(-DRAG_STEP, DRAG_STEP), maze)
            // Bloqueada por una pared en ambos ejes: hasta aquí llega.
            if (b == before) return b
        }
        return b
    }
}

object TiltMazes {
    fun random(difficulty: Difficulty, random: Random = Random.Default): TiltMazeGrid =
        TiltMazeGrid(all(difficulty).random(random))

    fun all(difficulty: Difficulty): List<List<String>> = when (difficulty) {
        Difficulty.EASY -> easy
        Difficulty.MEDIUM -> medium
        Difficulty.HARD -> hard
    }

    // Los mismos de iOS. Todos comprobados (también en las pruebas): la meta
    // siempre se alcanza desde la salida.

    private val easy = listOf(
        listOf(
            "#######",
            "#S..#.#",
            "#.#.#.#",
            "#.#...#",
            "#.###.#",
            "#....E#",
            "#######",
        ),
        listOf(
            "#######",
            "#...#E#",
            "#.#.#.#",
            "#.#...#",
            "#.#####",
            "#S....#",
            "#######",
        ),
        listOf(
            "#######",
            "#E#...#",
            "#.#.#.#",
            "#...#.#",
            "###.#.#",
            "#S....#",
            "#######",
        ),
    )

    private val medium = listOf(
        listOf(
            "#########",
            "#S..#...#",
            "#.#.#.#.#",
            "#.#...#.#",
            "#.#####.#",
            "#...#...#",
            "###.#.###",
            "#...#..E#",
            "#########",
        ),
        listOf(
            "#########",
            "#...#..E#",
            "#.#.#.#.#",
            "#.#...#.#",
            "#.###.#.#",
            "#...#.#.#",
            "#.#.#...#",
            "#S#.....#",
            "#########",
        ),
        listOf(
            "#########",
            "#E..#...#",
            "###.#.#.#",
            "#...#.#.#",
            "#.###.#.#",
            "#.....#.#",
            "#.###.#.#",
            "#S..#...#",
            "#########",
        ),
    )

    private val hard = listOf(
        listOf(
            "###########",
            "#S..#.....#",
            "#.#.#.###.#",
            "#.#...#...#",
            "#.#####.#.#",
            "#...#...#.#",
            "###.#.###.#",
            "#...#.#...#",
            "#.###.#.###",
            "#.....#..E#",
            "###########",
        ),
        listOf(
            "###########",
            "#...#.....#",
            "#.#.#.###.#",
            "#.#...#.#.#",
            "#.###.#.#.#",
            "#...#...#.#",
            "#.#.#####.#",
            "#.#.....#.#",
            "#.#####.#.#",
            "#S....#..E#",
            "###########",
        ),
        listOf(
            "###########",
            "#E#.......#",
            "#.#.#####.#",
            "#...#...#.#",
            "#.###.#.#.#",
            "#.#...#...#",
            "#.#.#####.#",
            "#.#.#.....#",
            "#.#.#.###.#",
            "#...#...#S#",
            "###########",
        ),
    )
}

// MARK: - Atrapa

object ReflexRules {
    val emojis = listOf("🐣", "☕️", "🌞", "⏰", "🥐", "🚀")

    fun required(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 10
        Difficulty.MEDIUM -> 15
        Difficulty.HARD -> 20
    }

    /** Milisegundos que un objetivo se deja ver antes de esconderse. */
    fun lifetimeMillis(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 1600
        Difficulty.MEDIUM -> 1200
        Difficulty.HARD -> 900
    }

    fun maxVisible(difficulty: Difficulty): Int = if (difficulty == Difficulty.HARD) 2 else 1

    /**
     * Un punto al azar con el objetivo entero dentro del escenario y sin pisar
     * los puntos a evitar. Si tras muchos intentos no hay sitio limpio (solo
     * pasaría en un escenario minúsculo) devuelve el último candidato: antes
     * solapar que dejar al jugador sin nada que tocar. Medidas en píxeles.
     */
    fun freeSpot(
        width: Float,
        height: Float,
        size: Float,
        gap: Float,
        occupied: List<Offset>,
        random: Random = Random.Default,
    ): Offset? {
        val inset = size / 2 + gap / 2
        if (width <= inset * 2 || height <= inset * 2) return null
        val minDistance = size + gap
        var candidate = Offset(width / 2, height / 2)
        repeat(40) {
            candidate = Offset(
                inset + random.nextFloat() * (width - inset * 2),
                inset + random.nextFloat() * (height - inset * 2),
            )
            if (occupied.all { (it - candidate).getDistance() >= minDistance }) return candidate
        }
        return candidate
    }
}
