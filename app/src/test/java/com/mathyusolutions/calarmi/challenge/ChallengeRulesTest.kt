package com.mathyusolutions.calarmi.challenge

import androidx.compose.ui.geometry.Offset
import com.mathyusolutions.calarmi.model.WakeChallenge.Difficulty
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengeRulesTest {
    private val random = Random(42)

    // MARK: - Cálculo

    /** Evalúa el texto del problema (sin precedencia rara: × antes que + y −). */
    private fun evaluate(text: String): Int {
        val tokens = text.split(" ")
        val terms = mutableListOf<Int>()
        val signs = mutableListOf(1)
        var i = 0
        var current = tokens[0].toInt()
        while (i + 2 <= tokens.lastIndex) {
            val op = tokens[i + 1]
            val value = tokens[i + 2].toInt()
            when (op) {
                "×" -> current *= value
                "+", "−" -> {
                    terms += current
                    signs += if (op == "+") 1 else -1
                    current = value
                }
                else -> error("Operador desconocido: $op")
            }
            i += 2
        }
        terms += current
        return terms.indices.sumOf { terms[it] * signs[it] }
    }

    @Test fun mathAnswersMatchTheTextAndAreNeverNegative() {
        for (difficulty in Difficulty.entries) {
            repeat(500) {
                val problem = MathProblem.random(difficulty, random)
                assertEquals(problem.text, evaluate(problem.text), problem.answer)
                assertTrue(problem.answer >= 0)
                assertTrue(problem.answer.toString().length <= MathProblem.MAX_DIGITS)
            }
        }
    }

    @Test fun hardMathIsAlwaysMultiplicationPlusAddend() {
        repeat(100) {
            val text = MathProblem.random(Difficulty.HARD, random).text
            assertTrue(text, Regex("""\d+ × \d \+ \d+""").matches(text))
        }
    }

    // MARK: - Memoria

    @Test fun memorySequencesNeverRepeatATileTwiceInARow() {
        repeat(200) {
            val length = MemoryRules.startLength(Difficulty.HARD) + 2
            val sequence = MemoryRules.makeSequence(length, random)
            assertEquals(length, sequence.size)
            assertTrue(sequence.all { it in 0 until MemoryRules.TILES })
            assertTrue(sequence.zipWithNext().none { (a, b) -> a == b })
        }
    }

    // MARK: - Ordenar

    @Test fun reshuffleKeepsTappedNumbersInPlace() {
        val numbers = (1..20).shuffled(random)
        val next = 8
        val shuffled = OrderRules.reshuffleRemaining(numbers, next, random)
        assertEquals(numbers.sorted(), shuffled.sorted())
        numbers.forEachIndexed { i, n -> if (n < next) assertEquals(n, shuffled[i]) }
    }

    // MARK: - Parejas

    @Test fun pairsDealEveryEmojiExactlyTwice() {
        for (difficulty in Difficulty.entries) {
            val cards = PairsRules.deal(difficulty, random)
            assertEquals(PairsRules.pairCount(difficulty) * 2, cards.size)
            assertTrue(cards.groupingBy { it }.eachCount().values.all { it == 2 })
        }
    }

    // MARK: - Colores

    @Test fun stroopWordAndInkDifferAndBothAreOptions() {
        var previous: StroopRound? = null
        repeat(300) {
            val count = if (it % 2 == 0) 4 else 6
            val round = StroopRound.random(count, previous, random)
            assertNotEquals(round.word, round.ink)
            assertEquals(count, round.options.size)
            assertEquals(count, round.options.toSet().size)
            assertTrue(round.ink in round.options && round.word in round.options)
            if (previous != null) assertNotEquals(previous!!.ink, round.ink)
            previous = round
        }
    }

    // MARK: - El distinto

    @Test fun oddRoundsChangePairAndKeepTheOddInsideTheGrid() {
        var previous: OddRound? = null
        repeat(200) {
            val round = OddRules.newRound(it + 1, previous?.common, 25, random)
            assertNotEquals(round.common, round.odd)
            assertTrue(round.oddIndex in 0 until 25)
            previous?.let { p -> assertTrue(round.common != p.common && round.odd != p.common) }
            previous = round
        }
    }

    // MARK: - Escribir

    @Test fun typingMarksTheFirstMismatch() {
        val phrase = "Hoy va a ser un gran día"
        assertNull(TypingRules.mismatchIndex(phrase, ""))
        assertNull(TypingRules.mismatchIndex(phrase, "Hoy va"))
        assertEquals(0, TypingRules.mismatchIndex(phrase, "hoy"))
        assertEquals(22, TypingRules.mismatchIndex(phrase, "Hoy va a ser un gran dia"))
        // Escribir de más también es un error.
        assertEquals(phrase.length, TypingRules.mismatchIndex(phrase, "$phrase!"))
    }

    @Test fun typingIgnoresTrailingSpacesAndDecomposedAccents() {
        val phrase = "Sonríe, ya es de día"
        assertTrue(TypingRules.matches(phrase, "$phrase  "))
        // «í» escrita como «i» + tilde combinante.
        val decomposed = "Sonríe, ya es de día"
        assertTrue(TypingRules.matches(phrase, decomposed))
        assertNull(TypingRules.mismatchIndex(phrase, decomposed))
        assertFalse(TypingRules.matches(phrase, "sonríe, ya es de día"))
    }

    // MARK: - Sacudir

    @Test fun oneShakeCountsOnceAndNeedsCalmBeforeTheNext() {
        val detector = ShakeDetector()
        // Un meneo largo: varias lecturas fuertes seguidas cuentan una sola vez.
        assertTrue(detector.process(2.2, 0.00))
        assertFalse(detector.process(2.4, 0.02))
        assertFalse(detector.process(0.1, 0.30))
        assertEquals(1, detector.shakes)
        // Calma y otra sacudida pasado el rebote: cuenta.
        assertFalse(detector.process(1.0, 0.40))
        assertTrue(detector.process(2.0, 0.60))
        assertEquals(2, detector.shakes)
        // Calma pero demasiado pronto: no cuenta.
        assertFalse(detector.process(1.0, 0.65))
        assertFalse(detector.process(2.0, 0.70))
        assertEquals(2, detector.shakes)
    }

    // MARK: - Caminar

    @Test fun peakDetectorCountsSteadyWalkingAndIgnoresStillness() {
        val walking = StepPeakDetector()
        // 10 s a 50 Hz caminando a 2 pasos por segundo (±0,3 g).
        for (i in 0 until 500) {
            val t = i / 50.0
            walking.process(1.0 + 0.3 * sin(2 * PI * 2.0 * t), t)
        }
        assertTrue("pasos: ${walking.steps}", walking.steps in 18..21)

        // Paso suave (±0,15 g), con el teléfono quieto en la mano: también cuenta.
        val gentle = StepPeakDetector()
        for (i in 0 until 500) {
            val t = i / 50.0
            gentle.process(1.0 + 0.15 * sin(2 * PI * 1.8 * t), t)
        }
        assertTrue("pasos: ${gentle.steps}", gentle.steps in 16..19)

        val still = StepPeakDetector()
        for (i in 0 until 500) still.process(1.0 + 0.02 * sin(i.toDouble()), i / 50.0)
        assertEquals(0, still.steps)
    }

    // MARK: - Flexiones

    @Test fun pushupCountsWhenComingBackUp() {
        val counter = PushupCounter()
        assertFalse(counter.setNear(true, flat = true, time = 0.0))
        assertTrue(counter.isDown)
        assertTrue(counter.setNear(false, flat = true, time = 0.5))
        assertEquals(1, counter.reps)
        // Tocar con la nariz también vale.
        assertFalse(counter.setTouching(true, flat = true, time = 1.5))
        assertTrue(counter.setTouching(false, flat = true, time = 1.8))
        assertEquals(2, counter.reps)
    }

    @Test fun pushupWithSensorAndTouchCountsOnce() {
        val counter = PushupCounter()
        // La nariz toca, luego la cara tapa el sensor (en iOS la pantalla se apaga
        // y el toque se cancela), y al subir se destapa: una sola flexión.
        counter.setTouching(true, flat = true, time = 0.0)
        counter.setNear(true, flat = true, time = 0.1)
        assertFalse(counter.setTouching(false, flat = true, time = 0.2))
        assertTrue(counter.isDown)
        assertTrue(counter.setNear(false, flat = true, time = 1.4))
        assertEquals(1, counter.reps)
    }

    @Test fun pushupNeedsAFlatPhoneAndAPause() {
        val counter = PushupCounter()
        // Con el teléfono en la mano (no plano) tapar el sensor no cuenta.
        counter.setNear(true, flat = false, time = 0.0)
        assertFalse(counter.setNear(false, flat = true, time = 0.5))
        assertEquals(0, counter.reps)
        // Plano: cuenta. Otra demasiado seguida, no.
        counter.setNear(true, flat = true, time = 1.0)
        assertTrue(counter.setNear(false, flat = true, time = 1.3))
        counter.setNear(true, flat = true, time = 1.4)
        assertFalse(counter.setNear(false, flat = true, time = 1.6))
        assertEquals(1, counter.reps)
    }

    @Test fun proximityNearMatchesTheSystemRule() {
        assertTrue(PushupRules.isNear(0f, 5f))
        assertFalse(PushupRules.isNear(5f, 5f))
        assertTrue(PushupRules.isNear(3f, 8f))
        assertFalse(PushupRules.isNear(8f, 8f))
        assertTrue(PushupRules.isNear(0f, 1f))
        assertFalse(PushupRules.isNear(1f, 1f))
        assertFalse(PushupRules.isNear(-1f, 5f))
    }

    @Test fun faceUpNeedsTheScreenToTheCeiling() {
        // Boca arriba (convención de iOS: z = −1): plano.
        val tracker = FaceUpTracker()
        assertTrue(tracker.process(0.0, 0.0, -1.0, 0.0))
        // Inclinado 35°: sigue plano por la histéresis.
        repeat(50) { tracker.process(sin(35 * PI / 180), 0.0, -kotlin.math.cos(35 * PI / 180), 0.02 * (it + 1)) }
        assertTrue(tracker.isFlat)
        // En vertical (en la mano): deja de estarlo.
        repeat(100) { tracker.process(0.0, -1.0, 0.0, 1.0 + 0.02 * it) }
        assertFalse(tracker.isFlat)
        // Boca abajo nunca cuenta.
        val facedown = FaceUpTracker()
        assertFalse(facedown.process(0.0, 0.0, 1.0, 0.0))
    }

    // MARK: - Flexiones con la cámara

    /**
     * Fotogramas a `fps` de `count` flexiones: los hombros bajan de `topY` a
     * `bottomY` y vuelven (un coseno de `period` s), con las manos quietas en
     * `wristY`. Con un segundo arriba antes y después y algo de ruido.
     */
    private fun pushupFrames(
        count: Int,
        topY: Double = 0.30,
        bottomY: Double = 0.52,
        wristY: Double = 0.62,
        period: Double = 1.8,
        fps: Double = 15.0,
        noise: Double = 0.008,
        bothSides: Boolean = true,
    ): List<Pair<Double, PushupJoints?>> {
        val rnd = Random(3)
        fun n() = (rnd.nextDouble() * 2 - 1) * noise
        val frames = mutableListOf<Pair<Double, PushupJoints?>>()
        val total = 1.0 + count * period + 1.0
        var i = 0
        while (i / fps <= total) {
            val t = i / fps
            val u = t - 1.0
            val depth = if (u >= 0 && u < count * period) (1 - kotlin.math.cos(2 * PI * u / period)) / 2 else 0.0
            val shoulder = topY + (bottomY - topY) * depth
            frames += t to PushupJoints(
                leftShoulderY = shoulder + n(),
                rightShoulderY = if (bothSides) shoulder + n() else null,
                leftWristY = wristY + n(),
                rightWristY = if (bothSides) wristY + n() else null,
            )
            i++
        }
        return frames
    }

    private fun countPushups(frames: List<Pair<Double, PushupJoints?>>): CameraPushupCounter {
        val counter = CameraPushupCounter()
        frames.forEach { (t, j) -> counter.process(j, t) }
        return counter
    }

    @Test fun cameraCountsPushupsFromTheFrontOrTheSide() {
        assertEquals(10, countPushups(pushupFrames(10)).reps)
        assertEquals("de lado", 10, countPushups(pushupFrames(10, bothSides = false)).reps)
        assertEquals("más lejos", 10, countPushups(pushupFrames(10, topY = 0.45, bottomY = 0.55, wristY = 0.6)).reps)
        assertEquals("rápidas a 10 fps", 10, countPushups(pushupFrames(10, period = 1.0, fps = 10.0)).reps)
        assertEquals("lentas", 5, countPushups(pushupFrames(5, period = 4.0)).reps)
    }

    @Test fun cameraIgnoresHalfPushupsAndStillness() {
        // Bajar solo un tercio no es una flexión.
        assertEquals(0, countPushups(pushupFrames(10, bottomY = 0.40)).reps)
        // Arriba quieto, con el ruido del modelo.
        assertEquals(0, countPushups(pushupFrames(0, noise = 0.02)).reps)
    }

    @Test fun cameraIgnoresWavingHandsInFrontOfIt() {
        // Sentado en la cama: los hombros quietos y las manos subiendo y bajando.
        val counter = CameraPushupCounter()
        for (i in 0 until 300) {
            val t = i / 15.0
            val wrist = 0.62 - 0.25 * (1 - kotlin.math.cos(2 * PI * t / 1.8)) / 2
            counter.process(PushupJoints(0.30, 0.30, wrist, wrist), t)
        }
        assertEquals(0, counter.reps)
    }

    @Test fun cameraKeepsCountingWhenThePersonVanishesAtTheBottom() {
        // Abajo el modelo pierde a la persona medio segundo (la cara lo tapa todo)
        // y una muñeca no se ve: la flexión cuenta igual.
        val frames = pushupFrames(5).map { (t, j) ->
            val u = (t - 1.0) % 1.8
            when {
                t > 1.0 && u in 0.7..1.2 -> t to null
                else -> t to j?.copy(rightWristY = null)
            }
        }
        val counter = countPushups(frames)
        assertEquals(5, counter.reps)
        assertTrue(counter.isVisible)
    }

    @Test fun cameraNeedsSomeoneInPosition() {
        val counter = CameraPushupCounter()
        assertEquals(CameraPushupCounter.Phase.SEARCHING, counter.phase)
        // Demasiado lejos: los hombros apenas están por encima de las manos.
        counter.process(PushupJoints(0.58, 0.58, 0.61, 0.61), 0.0)
        assertEquals(CameraPushupCounter.Phase.GET_READY, counter.phase)
        // En posición: arriba.
        counter.process(PushupJoints(0.30, 0.30, 0.62, 0.62), 0.1)
        assertEquals(CameraPushupCounter.Phase.UP, counter.phase)
        // Nadie durante más de un segundo: no se ve.
        counter.process(null, 1.5)
        assertFalse(counter.isVisible)
    }

    // MARK: - Sentadillas

    /**
     * El módulo de la aceleración (en g) de `count` sentadillas con un perfil de
     * mínimo tirón: bajar `range` metros en `down` s, pausa `pause` s, subir en
     * `up` s y descansar `top` s arriba. Con un segundo quieto antes y después.
     */
    private fun squats(
        count: Int,
        range: Double = 0.45,
        down: Double = 1.0,
        pause: Double = 0.2,
        up: Double = 1.0,
        top: Double = 0.3,
        hz: Double = 50.0,
        noise: Double = 0.02,
    ): List<Pair<Double, Double>> {
        val rnd = Random(7)
        fun accel(t: Double, duration: Double): Double {
            val s = t / duration
            return range / (duration * duration) * (60 * s - 180 * s * s + 120 * s * s * s)
        }
        val period = down + pause + up + top
        val samples = mutableListOf<Pair<Double, Double>>()
        var i = 0
        while (true) {
            val t = i / hz
            if (t > 1.0 + count * period + 1.5) break
            val u = t - 1.0
            var a = 0.0
            if (u >= 0 && u < count * period) {
                val p = u % period
                a = when {
                    p < down -> -accel(p, down)
                    p < down + pause -> 0.0
                    p < down + pause + up -> accel(p - down - pause, up)
                    else -> 0.0
                }
            }
            samples += t to 1.0 + a / 9.81 + (rnd.nextDouble() * 2 - 1) * noise
            i++
        }
        return samples
    }

    private fun wave(seconds: Double, frequency: Double, amplitude: Double, hz: Double = 50.0) =
        (0 until (seconds * hz).toInt()).map { i ->
            val t = i / hz
            t to kotlin.math.abs(1.0 + amplitude * sin(2 * PI * frequency * t))
        }

    private fun countSquats(samples: List<Pair<Double, Double>>): Int {
        val detector = SquatDetector()
        samples.forEach { (t, m) -> detector.process(m, t) }
        return detector.squats
    }

    @Test fun squatsCountAtAnyReasonablePace() {
        assertEquals(10, countSquats(squats(10)))
        assertEquals("rápidas", 10, countSquats(squats(10, down = 0.6, pause = 0.0, up = 0.6, top = 0.1)))
        assertEquals("lentas", 10, countSquats(squats(10, down = 1.6, pause = 0.4, up = 1.6, top = 0.5)))
        assertEquals("poco profundas", 10, countSquats(squats(10, range = 0.3, down = 1.6, up = 1.6)))
        assertEquals("pausa abajo", 10, countSquats(squats(10, pause = 1.0)))
        assertEquals("pausa arriba", 10, countSquats(squats(10, top = 2.0)))
        assertEquals("más ruido", 10, countSquats(squats(10, noise = 0.05)))
        assertEquals("a 200 Hz", 10, countSquats(squats(10, hz = 200.0)))
    }

    @Test fun walkingShakingAndStillnessAreNotSquats() {
        assertEquals("quieto", 0, countSquats(squats(0)))
        assertEquals("caminar", 0, countSquats(wave(10.0, 2.0, 0.3)))
        assertEquals("caminar despacio", 0, countSquats(wave(10.0, 1.6, 0.3)))
        assertEquals("sacudir", 0, countSquats(wave(10.0, 4.0, 1.5)))
        assertEquals("sacudir suave", 0, countSquats(wave(10.0, 3.0, 0.6)))
        assertEquals("sacudir lento", 0, countSquats(wave(10.0, 2.0, 0.4)))
    }

    // MARK: - Laberinto

    private fun path(maze: TiltMazeGrid): List<Pair<Int, Int>>? {
        val start = maze.start
        val previous = mutableMapOf(start to start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            if (cell == maze.exit) {
                val result = mutableListOf(cell)
                var c = cell
                while (c != start) {
                    c = previous.getValue(c)
                    result += c
                }
                return result.reversed()
            }
            val (r, c) = cell
            for (next in listOf(r - 1 to c, r + 1 to c, r to c - 1, r to c + 1)) {
                if (!maze.isWall(next.first, next.second) && next !in previous) {
                    previous[next] = cell
                    queue += next
                }
            }
        }
        return null
    }

    @Test fun everyMazeHasAPathFromStartToExit() {
        for (difficulty in Difficulty.entries) {
            for (lines in TiltMazes.all(difficulty)) {
                val maze = TiltMazeGrid(lines)
                assertTrue(lines.all { it.length == maze.size })
                assertNotNull(lines.joinToString("\n"), path(maze))
            }
        }
    }

    @Test fun draggingAlongThePathReachesTheExit() {
        for (difficulty in Difficulty.entries) {
            for (lines in TiltMazes.all(difficulty)) {
                val maze = TiltMazeGrid(lines)
                var ball = TiltMazeBall.at(maze.start.first, maze.start.second)
                for ((r, c) in path(maze)!!) ball = TiltPhysics.drag(ball, c + 0.5, r + 0.5, maze)
                assertTrue(lines.joinToString("\n"), maze.isExit(ball))
            }
        }
    }

    @Test fun gravityNeverPushesTheBallThroughWalls() {
        for (lines in TiltMazes.all(Difficulty.HARD)) {
            val maze = TiltMazeGrid(lines)
            var ball = TiltMazeBall.at(maze.start.first, maze.start.second)
            // Teléfono muy inclinado cambiando de lado cada segundo, a 60 Hz.
            for (i in 0 until 60 * 20) {
                val phase = (i / 60) % 4
                val gx = if (phase == 0) 1.0 else if (phase == 2) -1.0 else 0.3
                val gy = if (phase == 1) 1.0 else if (phase == 3) -1.0 else -0.3
                ball = TiltPhysics.step(ball, gx, gy, 1.0 / 60, maze).ball
                val r = TiltMazeBall.RADIUS
                for (x in listOf(ball.x - r, ball.x + r)) {
                    for (y in listOf(ball.y - r, ball.y + r)) {
                        assertFalse("bola en pared: $ball", maze.isWall(y.toInt(), x.toInt()))
                    }
                }
            }
        }
    }

    @Test fun flatPhoneLetsTheBallStop() {
        val maze = TiltMazeGrid(TiltMazes.all(Difficulty.EASY).first())
        var ball = TiltMazeBall.at(maze.start.first, maze.start.second).copy(vx = 2.0)
        repeat(240) { ball = TiltPhysics.step(ball, 0.01, -0.01, 1.0 / 60, maze).ball }
        assertTrue(kotlin.math.abs(ball.vx) < 0.05 && kotlin.math.abs(ball.vy) < 0.05)
    }

    // MARK: - Atrapa

    @Test fun reflexSpotsStayInsideAndApartFromOthers() {
        val occupied = mutableListOf<Offset>()
        repeat(100) {
            val spot = ReflexRules.freeSpot(900f, 800f, 160f, 30f, occupied.takeLast(2), random)!!
            assertTrue(spot.x in 95f..805f && spot.y in 95f..705f)
            occupied.takeLast(2).forEach { assertTrue((it - spot).getDistance() >= 190f) }
            occupied += spot
        }
        assertNull(ReflexRules.freeSpot(100f, 100f, 160f, 30f, emptyList(), random))
    }
}
