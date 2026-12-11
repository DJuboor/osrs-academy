package core.tools

val tick: Int get() = core.ServerConstants.TICK_MS.toInt() //ms, the academy's dial
const val second = 1000 //ms
const val cycle = 20 //ms

fun secondsToTicks(seconds: Int): Int {
    val seconds = seconds * second //seconds -> ms
    return seconds / tick //returns an int with the closest number of ticks to the desired number of seconds possible
}

fun ticksToSeconds(ticks: Int): Int {
    val ticksMs = ticks * tick
    return ticksMs / 1000
}

fun cyclesToTicks (cycles: Int) : Int {
    val cyclesPerTick = tick / cycle
    return kotlin.math.ceil (cycles / cyclesPerTick.toDouble()).toInt()
}

fun ticksToCycles (ticks: Int) : Int {
    return ticks * (tick / cycle)
}

fun minutesToTicks(minutes: Int): Int {
    val minutesMs = minutes * 60 * 1000
    return minutesMs / tick
}

val ticksPerSecond  get() = second / tick
val ticksPerMinute  get() = 60 * second / tick // academy: not 60 * ticksPerSecond, whose whole ticks a second made a minute 120 ticks (48 s) on a 400 ms world
