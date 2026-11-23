package raf.console.quran7hours.data

/** Pure-JVM safety rules; tested without Android, shared by the real download client. */
internal object Q7HHttpRangePolicy {
    private val contentRangePattern=Regex("bytes (\\d+)-(\\d+)/(\\d+)")
    fun validPartial(requestedOffset:Long, expectedLength:Long, contentRange:String?):Boolean {
        val groups=contentRangePattern.matchEntire(contentRange.orEmpty())?.groupValues ?: return false
        val start=groups[1].toLongOrNull() ?: return false
        val end=groups[2].toLongOrNull() ?: return false
        val total=groups[3].toLongOrNull() ?: return false
        return expectedLength>0 && requestedOffset>=0 && start==requestedOffset &&
            end>=start && end<total && total==expectedLength
    }
    fun shouldDiscardPartial(status:Int, existingLength:Long):Boolean =
        existingLength>0 && (status==200 || status==416)
}
