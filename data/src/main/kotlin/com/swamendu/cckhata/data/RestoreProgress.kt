package com.swamendu.cckhata.data

/**
 * How far a restore has got.
 *
 * Ported from the Android app, which learned this the hard way: a five thousand bill restore used
 * to look like a freeze, because nothing moved on screen for a minute and a shopkeeper's first
 * instinct is to kill the window. That is the worst thing they could do.
 *
 * The bar is a real fraction, not a spinner. The file says how many rows it holds **before the
 * first one is written**, so the total is known from the start.
 */
class RestoreProgress {

    data class State(val step: String, val done: Int, val total: Int, val running: Boolean) {
        /** 0 to 1, for a bar. */
        val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    }

    @Volatile
    var state: State = State("", 0, 0, false)
        private set

    private var rowsDone = 0
    private var rowsTotal = 1

    /**
     * Rows are 85% of the work. The customer rebuild and the totals check are the rest, and
     * without that split the bar reached 100% and then sat there for twenty seconds.
     */
    fun begin(step: String, total: Int) {
        rowsDone = 0
        rowsTotal = if (total < 1) 1 else total
        state = State(step, 0, rowsTotal, true)
    }

    fun step(label: String) {
        state = State(label, state.done, rowsTotal, true)
    }

    fun tick(n: Int = 1) {
        rowsDone += n
        // publishing every row would cost more than the insert it reports
        if (rowsDone % 25 == 0 || rowsDone >= rowsTotal) {
            state = State(state.step, rowsDone * 85 / 100, rowsTotal, true)
        }
    }

    fun end() {
        state = State("", 0, 0, false)
    }

    val running: Boolean get() = state.running
}
