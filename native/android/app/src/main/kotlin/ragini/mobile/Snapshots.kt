package ragini.mobile

import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ragini.core.RecordSummary
import ragini.core.SavedFigures
import ragini.core.Stats
import ragini.core.UnpaidTotals

/** A value from the server and when it arrived, in milliseconds since 1970. */
class Snapshot<out T : Any>(val value: T, val fetchedAt: Long)

/** Something else that keeps what the signed-in user has loaded. */
internal interface HoldsUserData {
    fun forgetUserData()
}

/**
 * The last known value of everything the app has read, so that a screen can
 * show something at once. All of it is in memory only, except the Home figures:
 * those hold no patient details and are also kept on disk for the next launch.
 *
 * Use it on the main thread. Loads fill it by themselves; see `rememberLoad`.
 */
class Snapshots internal constructor(private val scope: CoroutineScope) {
    // The least recently used goes first: every search adds a list of records.
    private val latest = object : LinkedHashMap<String, Snapshot<*>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Snapshot<*>>) = size > MOST_KEPT
    }

    // Weak: a screen that is gone for good takes its data with it.
    private val others = WeakHashMap<HoldsUserData, Unit>()

    private var userId: Int? = null
    private var store: FigureStore? = null

    /**
     * Changes when everything is thrown away. A value asked for before that
     * belongs to someone who has signed out since.
     */
    @Volatile
    internal var epoch: Int = 0
        private set

    /** Null when it is not known, or has been thrown away. */
    @Suppress("UNCHECKED_CAST") // Every key always stands for the same type.
    fun <T : Any> get(key: String): Snapshot<T>? = latest[key] as Snapshot<T>?

    /** @param askedIn the [epoch] in which the value was asked for. */
    internal fun put(key: String, value: Any, fetchedAt: Long, askedIn: Int) {
        if (askedIn != epoch || userId == null) return
        latest[key] = Snapshot(value, fetchedAt)
        if (key == STATS || key == DUES) saveFigures()
    }

    internal fun forget(key: String) {
        latest.remove(key)
    }

    /**
     * Notes the row that was tapped in a list, so that the record's page can
     * show what the row already said while the rest is on its way.
     *
     * @param fetchedAt when that list was fetched.
     */
    fun noteRow(record: RecordSummary, fetchedAt: Long) =
        put(rowKey(record.id), record, fetchedAt, epoch)

    fun row(id: Int): Snapshot<RecordSummary>? = get(rowKey(id))

    /** Empties [holder] as well when everything is thrown away. */
    internal fun clearsToo(holder: HoldsUserData) {
        others[holder] = Unit
    }

    /** Starts off with what the last launch left on disk, if it is this user's. */
    internal fun restore(store: FigureStore, saved: SavedFigures?, userId: Int?) {
        this.store = store
        this.userId = userId
        if (saved == null) return
        if (saved.userId != userId) {
            scope.launch(Dispatchers.IO) { synchronized(store) { store.delete() } }
            return
        }
        saved.stats?.let { latest[STATS] = Snapshot(it, saved.statsAt) }
        saved.dues?.let { latest[DUES] = Snapshot(it, saved.duesAt) }
    }

    /** Throws everything away, on disk too, unless it is this user's already. */
    internal fun belongTo(user: Int?) {
        if (user == userId) return
        userId = user
        epoch++
        latest.clear()
        others.keys.toList().forEach { it.forgetUserData() }
        others.clear()
        val store = store ?: return
        scope.launch(Dispatchers.IO) { synchronized(store) { store.delete() } }
    }

    private fun saveFigures() {
        val store = store ?: return
        val stats = get<Stats>(STATS)
        val dues = get<UnpaidTotals>(DUES)
        val figures = SavedFigures(
            format = SavedFigures.FORMAT,
            userId = userId ?: return,
            stats = stats?.value,
            statsAt = stats?.fetchedAt ?: 0,
            dues = dues?.value,
            duesAt = dues?.fetchedAt ?: 0,
        )
        val savedIn = epoch
        scope.launch(Dispatchers.IO) {
            // Signing out may have come in between, and deletes the file.
            synchronized(store) { if (savedIn == epoch) store.write(figures) }
        }
    }

    companion object {
        /** The keys of the two loads that are also kept on disk. */
        const val STATS = "stats"
        const val DUES = "dues-by-day"

        fun recordKey(id: Int): String = "record/$id"

        private fun rowKey(id: Int) = "row/$id"
        private const val MOST_KEPT = 150
    }
}
