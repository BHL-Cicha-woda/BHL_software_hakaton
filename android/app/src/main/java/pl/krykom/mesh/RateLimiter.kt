package pl.krykom.mesh

/** Sliding-window counters: at most [limit] events per key in [windowMs]. */
class RateLimiter {
    private val events = HashMap<String, ArrayDeque<Long>>()

    fun tryAcquire(key: String, limit: Int, windowMs: Long, now: Long): Boolean {
        val q = events.getOrPut(key) { ArrayDeque() }
        while (q.isNotEmpty() && q.first() <= now - windowMs) q.removeFirst()
        if (q.size >= limit) return false
        q.addLast(now)
        return true
    }

    /** Check several limits atomically: either all are consumed or none. */
    fun tryAcquireAll(rules: List<Triple<String, Int, Long>>, now: Long): Boolean {
        for ((key, limit, window) in rules) {
            val q = events.getOrPut(key) { ArrayDeque() }
            while (q.isNotEmpty() && q.first() <= now - window) q.removeFirst()
            if (q.size >= limit) return false
        }
        rules.forEach { (key, _, _) -> events.getValue(key).addLast(now) }
        return true
    }
}
