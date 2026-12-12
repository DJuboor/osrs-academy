package core.api

/**
 * An interface for writing content that allows the class to execute code when the server is started.
 */
interface StartupListener : ContentInterface {
    /**
     * NOTE: This should NOT reference nonstatic class-local variables.
     */
    fun startup()
}

/**
 * academy: a startup that reads or writes the world's live state: the server store, the databases, the Grand Exchange,
 * saves and files in the data folder, bots, ports, timers off the tick. Live startups run after the static ones (spawns,
 * scenery, zones, the planner) and after a ship's standby is told to go (platform.live.Standby). An annotation, not an
 * interface member, so the Java startups need nothing.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class LiveStartup
