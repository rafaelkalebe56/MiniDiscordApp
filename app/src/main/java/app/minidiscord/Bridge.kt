package app.minidiscord

object Bridge {
    @Volatile var frame: ((ByteArray) -> Unit)? = null
    @Volatile var event: ((String) -> Unit)? = null
    @Volatile var videoReady = true
}
